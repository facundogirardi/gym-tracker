package api

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"math"
	"regexp"
	"slices"
	"time"

	"github.com/facundogirardi/gym-tracker/internal/model"
)

var itemIDRE = regexp.MustCompile(`^[A-Za-z0-9_-]{6,64}$`)

// decodeStrict lee el JSON rechazando campos desconocidos.
func decodeStrict(raw json.RawMessage, v any) error {
	dec := json.NewDecoder(bytes.NewReader(raw))
	dec.DisallowUnknownFields()
	if err := dec.Decode(v); err != nil {
		return fmt.Errorf("datos inválidos: %w", err)
	}
	return nil
}

// normalize valida el contenido de un ítem según su tipo y lo devuelve como JSON limpio.
// Los textos largos se recortan y los números se acotan (no se rechaza el ítem: quedaría
// trabado en el teléfono); solo se rechaza lo que no tiene arreglo (fecha inválida, JSON roto).
func normalize(kind string, raw json.RawMessage) (string, error) {
	if len(raw) == 0 || string(raw) == "null" {
		return "", errors.New("faltan los datos")
	}
	var v any
	switch kind {
	case model.KindExercise:
		var d model.ExerciseData
		if err := decodeStrict(raw, &d); err != nil {
			return "", err
		}
		d.Name = clip(d.Name, 80)
		if d.Name == "" {
			return "", errors.New("el ejercicio necesita un nombre")
		}
		d.Muscle = oneOf(d.Muscle, model.Muscles, "otro")
		d.Equipment = oneOf(d.Equipment, model.Equipment, "otro")
		d.Notes = clip(d.Notes, 1000)
		v = d
	case model.KindRoutine:
		var d model.RoutineData
		if err := decodeStrict(raw, &d); err != nil {
			return "", err
		}
		d.Name = clip(d.Name, 80)
		if d.Name == "" {
			d.Name = "Rutina"
		}
		d.Notes = clip(d.Notes, 2000)
		d.Days = capLen(d.Days, 14)
		for i := range d.Days {
			day := &d.Days[i]
			day.Name = clip(day.Name, 60)
			if day.Name == "" {
				day.Name = fmt.Sprintf("Día %d", i+1)
			}
			day.Exercises = capLen(day.Exercises, 40)
			for j := range day.Exercises {
				e := &day.Exercises[j]
				e.ExerciseID = clip(e.ExerciseID, 64)
				e.Sets = clampInt(e.Sets, 0, 30)
				e.Reps = clip(e.Reps, 20)
				e.Weight = clampF(e.Weight, -500, 2000)
				e.RestSec = clampInt(e.RestSec, 0, 1800)
				e.Notes = clip(e.Notes, 500)
			}
			if day.Exercises == nil {
				day.Exercises = []model.RoutineExercise{}
			}
		}
		if d.Days == nil {
			d.Days = []model.RoutineDay{}
		}
		v = d
	case model.KindWorkout:
		var d model.WorkoutData
		if err := decodeStrict(raw, &d); err != nil {
			return "", err
		}
		if !validDate(d.Date) {
			return "", errors.New("fecha inválida (AAAA-MM-DD)")
		}
		d.StartedAt = max(d.StartedAt, 0)
		d.EndedAt = max(d.EndedAt, 0)
		d.RoutineID = clip(d.RoutineID, 64)
		d.DayName = clip(d.DayName, 60)
		d.Name = clip(d.Name, 80)
		d.Notes = clip(d.Notes, 2000)
		d.Exercises = capLen(d.Exercises, 50)
		for i := range d.Exercises {
			e := &d.Exercises[i]
			e.ExerciseID = clip(e.ExerciseID, 64)
			e.Notes = clip(e.Notes, 500)
			e.RestSec = clampInt(e.RestSec, 0, 1800)
			e.Sets = capLen(e.Sets, 50)
			for j := range e.Sets {
				s := &e.Sets[j]
				s.Reps = clampInt(s.Reps, 0, 10000)
				s.Weight = clampF(s.Weight, -500, 2000)
			}
			if e.Sets == nil {
				e.Sets = []model.WorkoutSet{}
			}
		}
		if d.Exercises == nil {
			d.Exercises = []model.WorkoutExercise{}
		}
		v = d
	case model.KindMeasurement:
		var d model.MeasurementData
		if err := decodeStrict(raw, &d); err != nil {
			return "", err
		}
		if !validDate(d.Date) {
			return "", errors.New("fecha inválida (AAAA-MM-DD)")
		}
		vals := map[string]float64{}
		for _, t := range model.MeasureTypes {
			if x, ok := d.Values[t.Key]; ok && x > 0 && x <= t.Max && !math.IsNaN(x) {
				vals[t.Key] = math.Round(x*100) / 100
			}
		}
		d.Values = vals
		d.Notes = clip(d.Notes, 1000)
		v = d
	default:
		return "", errors.New("tipo inválido")
	}
	b, err := json.Marshal(v)
	if err != nil {
		return "", err
	}
	if len(b) > 256<<10 {
		return "", errors.New("el ítem es demasiado grande")
	}
	return string(b), nil
}

func validDate(s string) bool {
	t, err := time.Parse("2006-01-02", s)
	return err == nil && t.Year() >= 1970 && t.Year() <= 2200
}

func oneOf(v string, valid []string, def string) string {
	if slices.Contains(valid, v) {
		return v
	}
	return def
}

func capLen[T any](xs []T, n int) []T {
	if len(xs) > n {
		return xs[:n]
	}
	return xs
}

func clampInt(v, lo, hi int) int { return min(max(v, lo), hi) }

func clampF(v, lo, hi float64) float64 {
	if math.IsNaN(v) || math.IsInf(v, 0) {
		return 0
	}
	return math.Round(min(max(v, lo), hi)*100) / 100
}
