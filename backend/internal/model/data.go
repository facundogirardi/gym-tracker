package model

// Contenido de cada tipo de ítem. El servidor lo valida (con DisallowUnknownFields y límites
// de largo) antes de guardarlo, y los clientes lo leen con los mismos nombres de campo.

// Grupos musculares y equipamiento.
var (
	Muscles   = []string{"pecho", "espalda", "hombros", "biceps", "triceps", "antebrazos", "cuadriceps", "isquios", "gluteos", "gemelos", "abdomen", "cardio", "cuerpo_completo", "otro"}
	Equipment = []string{"barra", "mancuernas", "maquina", "polea", "peso_corporal", "kettlebell", "banda", "smith", "otro"}
)

// Medidas corporales: clave, nombre y unidad.
type MeasureType struct {
	Key   string  `json:"key"`
	Label string  `json:"label"`
	Unit  string  `json:"unit"`
	Max   float64 `json:"-"`
}

var MeasureTypes = []MeasureType{
	{"peso", "Peso corporal", "kg", 500},
	{"grasa", "Grasa corporal", "%", 80},
	{"musculo", "Masa muscular", "kg", 200},
	{"cintura", "Cintura", "cm", 300},
	{"cadera", "Cadera", "cm", 300},
	{"pecho", "Pecho", "cm", 300},
	{"hombros", "Hombros", "cm", 300},
	{"brazo", "Brazo", "cm", 100},
	{"antebrazo", "Antebrazo", "cm", 100},
	{"muslo", "Muslo", "cm", 150},
	{"gemelo", "Gemelo", "cm", 100},
	{"cuello", "Cuello", "cm", 100},
}

// ExerciseData es un ejercicio propio del usuario.
type ExerciseData struct {
	Name      string `json:"name"`
	Muscle    string `json:"muscle"`
	Equipment string `json:"equipment"`
	Notes     string `json:"notes"`
}

// RoutineExercise es un ejercicio dentro de un día de rutina.
type RoutineExercise struct {
	ExerciseID string  `json:"exercise_id"`
	Sets       int     `json:"sets"`
	Reps       string  `json:"reps"`   // "10", "8-12", "al fallo"
	Weight     float64 `json:"weight"` // kg sugeridos (0 = libre)
	RestSec    int     `json:"rest_sec"`
	Notes      string  `json:"notes"`
}

// RoutineDay es un día de la rutina (Día A, Pecho y tríceps…).
type RoutineDay struct {
	Name      string            `json:"name"`
	Exercises []RoutineExercise `json:"exercises"`
}

// RoutineData es una rutina.
type RoutineData struct {
	Name     string       `json:"name"`
	Notes    string       `json:"notes"`
	Archived bool         `json:"archived"`
	Days     []RoutineDay `json:"days"`
}

// WorkoutSet es una serie hecha.
type WorkoutSet struct {
	Reps   int     `json:"reps"`
	Weight float64 `json:"weight"` // kg
	Done   bool    `json:"done"`
	Warmup bool    `json:"warmup"` // de aproximación: no cuenta para récords ni volumen
}

// WorkoutExercise es un ejercicio dentro de un entrenamiento.
type WorkoutExercise struct {
	ExerciseID string       `json:"exercise_id"`
	Notes      string       `json:"notes"`
	RestSec    int          `json:"rest_sec"`
	Sets       []WorkoutSet `json:"sets"`
}

// WorkoutData es un entrenamiento. Mientras EndedAt es 0 está en curso.
type WorkoutData struct {
	Date      string            `json:"date"`       // AAAA-MM-DD
	StartedAt int64             `json:"started_at"` // ms Unix
	EndedAt   int64             `json:"ended_at"`   // ms Unix; 0 = en curso
	RoutineID string            `json:"routine_id"`
	DayName   string            `json:"day_name"`
	Name      string            `json:"name"`
	Notes     string            `json:"notes"`
	Exercises []WorkoutExercise `json:"exercises"`
}

// MeasurementData son las medidas de un día.
type MeasurementData struct {
	Date   string             `json:"date"` // AAAA-MM-DD
	Values map[string]float64 `json:"values"`
	Notes  string             `json:"notes"`
}
