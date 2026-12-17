// Package catalog es la lista fija de ejercicios que trae la aplicación. Sus IDs empiezan con
// "b-" y nunca cambian: las rutinas y los entrenamientos los referencian. Los ejercicios que
// agrega cada usuario son ítems sincronizados (tipo exercise) con IDs generados.
package catalog

// Exercise es un ejercicio del catálogo.
type Exercise struct {
	ID        string `json:"id"`
	Name      string `json:"name"`
	Muscle    string `json:"muscle"`
	Equipment string `json:"equipment"`
}

func ex(id, name, muscle, equipment string) Exercise {
	return Exercise{ID: "b-" + id, Name: name, Muscle: muscle, Equipment: equipment}
}

// All es el catálogo completo.
var All = []Exercise{
	// Pecho
	ex("press-banca", "Press de banca", "pecho", "barra"),
	ex("press-inclinado-barra", "Press inclinado con barra", "pecho", "barra"),
	ex("press-declinado", "Press declinado", "pecho", "barra"),
	ex("press-mancuernas", "Press con mancuernas", "pecho", "mancuernas"),
	ex("press-inclinado-mancuernas", "Press inclinado con mancuernas", "pecho", "mancuernas"),
	ex("aperturas-mancuernas", "Aperturas con mancuernas", "pecho", "mancuernas"),
	ex("cruce-poleas", "Cruce de poleas", "pecho", "polea"),
	ex("peck-deck", "Peck deck (contractor)", "pecho", "maquina"),
	ex("press-pecho-maquina", "Press de pecho en máquina", "pecho", "maquina"),
	ex("flexiones", "Flexiones de brazos", "pecho", "peso_corporal"),
	ex("fondos-pecho", "Fondos en paralelas", "pecho", "peso_corporal"),
	// Espalda
	ex("dominadas", "Dominadas", "espalda", "peso_corporal"),
	ex("dominadas-supinas", "Dominadas supinas", "espalda", "peso_corporal"),
	ex("jalon-pecho", "Jalón al pecho", "espalda", "polea"),
	ex("jalon-agarre-cerrado", "Jalón con agarre cerrado", "espalda", "polea"),
	ex("remo-barra", "Remo con barra", "espalda", "barra"),
	ex("remo-mancuerna", "Remo con mancuerna a una mano", "espalda", "mancuernas"),
	ex("remo-polea-baja", "Remo en polea baja", "espalda", "polea"),
	ex("remo-maquina", "Remo en máquina", "espalda", "maquina"),
	ex("remo-t", "Remo en T", "espalda", "barra"),
	ex("peso-muerto", "Peso muerto", "espalda", "barra"),
	ex("pullover-polea", "Pullover en polea", "espalda", "polea"),
	ex("hiperextensiones", "Hiperextensiones lumbares", "espalda", "peso_corporal"),
	// Hombros
	ex("press-militar", "Press militar", "hombros", "barra"),
	ex("press-hombro-mancuernas", "Press de hombros con mancuernas", "hombros", "mancuernas"),
	ex("press-arnold", "Press Arnold", "hombros", "mancuernas"),
	ex("press-hombro-maquina", "Press de hombros en máquina", "hombros", "maquina"),
	ex("elevaciones-laterales", "Elevaciones laterales", "hombros", "mancuernas"),
	ex("elevaciones-laterales-polea", "Elevaciones laterales en polea", "hombros", "polea"),
	ex("elevaciones-frontales", "Elevaciones frontales", "hombros", "mancuernas"),
	ex("pajaro", "Pájaro (deltoides posterior)", "hombros", "mancuernas"),
	ex("face-pull", "Face pull", "hombros", "polea"),
	ex("remo-al-menton", "Remo al mentón", "hombros", "barra"),
	ex("encogimientos", "Encogimientos de trapecio", "hombros", "mancuernas"),
	// Bíceps
	ex("curl-barra", "Curl con barra", "biceps", "barra"),
	ex("curl-barra-z", "Curl con barra Z", "biceps", "barra"),
	ex("curl-mancuernas", "Curl con mancuernas", "biceps", "mancuernas"),
	ex("curl-martillo", "Curl martillo", "biceps", "mancuernas"),
	ex("curl-concentrado", "Curl concentrado", "biceps", "mancuernas"),
	ex("curl-predicador", "Curl en banco Scott", "biceps", "barra"),
	ex("curl-polea", "Curl en polea", "biceps", "polea"),
	// Tríceps
	ex("press-frances", "Press francés", "triceps", "barra"),
	ex("extension-polea", "Extensión de tríceps en polea", "triceps", "polea"),
	ex("extension-soga", "Extensión con soga", "triceps", "polea"),
	ex("extension-tras-nuca", "Extensión tras nuca", "triceps", "mancuernas"),
	ex("patada-triceps", "Patada de tríceps", "triceps", "mancuernas"),
	ex("press-cerrado", "Press de banca agarre cerrado", "triceps", "barra"),
	ex("fondos-banco", "Fondos en banco", "triceps", "peso_corporal"),
	// Antebrazos
	ex("curl-muneca", "Curl de muñeca", "antebrazos", "barra"),
	ex("paseo-granjero", "Paseo del granjero", "antebrazos", "mancuernas"),
	// Piernas
	ex("sentadilla", "Sentadilla", "cuadriceps", "barra"),
	ex("sentadilla-frontal", "Sentadilla frontal", "cuadriceps", "barra"),
	ex("sentadilla-goblet", "Sentadilla goblet", "cuadriceps", "mancuernas"),
	ex("sentadilla-hack", "Sentadilla hack", "cuadriceps", "maquina"),
	ex("sentadilla-bulgara", "Sentadilla búlgara", "cuadriceps", "mancuernas"),
	ex("prensa", "Prensa de piernas", "cuadriceps", "maquina"),
	ex("extension-cuadriceps", "Extensión de cuádriceps", "cuadriceps", "maquina"),
	ex("estocadas", "Estocadas", "cuadriceps", "mancuernas"),
	ex("sentadilla-smith", "Sentadilla en Smith", "cuadriceps", "smith"),
	ex("peso-muerto-rumano", "Peso muerto rumano", "isquios", "barra"),
	ex("curl-femoral-acostado", "Curl femoral acostado", "isquios", "maquina"),
	ex("curl-femoral-sentado", "Curl femoral sentado", "isquios", "maquina"),
	ex("buenos-dias", "Buenos días", "isquios", "barra"),
	ex("hip-thrust", "Hip thrust", "gluteos", "barra"),
	ex("patada-gluteo-polea", "Patada de glúteo en polea", "gluteos", "polea"),
	ex("abductores", "Abductores en máquina", "gluteos", "maquina"),
	ex("aductores", "Aductores en máquina", "cuadriceps", "maquina"),
	ex("puente-gluteo", "Puente de glúteo", "gluteos", "peso_corporal"),
	ex("gemelos-de-pie", "Gemelos de pie", "gemelos", "maquina"),
	ex("gemelos-sentado", "Gemelos sentado", "gemelos", "maquina"),
	ex("gemelos-prensa", "Gemelos en prensa", "gemelos", "maquina"),
	// Abdomen
	ex("plancha", "Plancha", "abdomen", "peso_corporal"),
	ex("crunch", "Crunch abdominal", "abdomen", "peso_corporal"),
	ex("crunch-polea", "Crunch en polea", "abdomen", "polea"),
	ex("elevacion-piernas", "Elevación de piernas colgado", "abdomen", "peso_corporal"),
	ex("rueda-abdominal", "Rueda abdominal", "abdomen", "otro"),
	ex("russian-twist", "Russian twist", "abdomen", "peso_corporal"),
	ex("pallof", "Press Pallof", "abdomen", "polea"),
	// Cuerpo completo y cardio
	ex("kettlebell-swing", "Swing con kettlebell", "cuerpo_completo", "kettlebell"),
	ex("cargada", "Cargada de potencia", "cuerpo_completo", "barra"),
	ex("burpees", "Burpees", "cuerpo_completo", "peso_corporal"),
	ex("thruster", "Thruster", "cuerpo_completo", "barra"),
	ex("cinta", "Cinta", "cardio", "maquina"),
	ex("bicicleta", "Bicicleta fija", "cardio", "maquina"),
	ex("eliptico", "Elíptico", "cardio", "maquina"),
	ex("remo-ergometro", "Remo ergómetro", "cardio", "maquina"),
	ex("soga", "Saltar la soga", "cardio", "otro"),
}

var byID = func() map[string]Exercise {
	m := make(map[string]Exercise, len(All))
	for _, e := range All {
		m[e.ID] = e
	}
	return m
}()

// Get busca un ejercicio del catálogo.
func Get(id string) (Exercise, bool) { e, ok := byID[id]; return e, ok }
