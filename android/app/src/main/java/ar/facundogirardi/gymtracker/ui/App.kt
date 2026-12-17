@file:OptIn(ExperimentalMaterial3Api::class)

package ar.facundogirardi.gymtracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ar.facundogirardi.gymtracker.BuildConfig
import ar.facundogirardi.gymtracker.data.Api
import ar.facundogirardi.gymtracker.data.ApiException
import ar.facundogirardi.gymtracker.data.Repo
import ar.facundogirardi.gymtracker.data.SyncState
import ar.facundogirardi.gymtracker.data.User
import kotlinx.coroutines.launch

enum class Tab(val icon: String, val label: String) {
    HOME("🏠", "Inicio"), TRAIN("🏋️", "Entrenar"), HISTORY("📅", "Historial"), PROGRESS("📈", "Progreso"), MORE("☰", "Más")
}

/** Pantallas que se abren encima de las pestañas. */
sealed interface Screen {
    data class WorkoutEdit(val id: String) : Screen
    data class RoutineEdit(val id: String?) : Screen
    data object Routines : Screen
    data object Exercises : Screen
    data object Measurements : Screen
    data object Settings : Screen
    data object ChangePassword : Screen
    data class ExerciseProgress(val id: String) : Screen
}

class Nav(val tab: Tab, val stack: List<Screen>) {
    val current: Screen? get() = stack.lastOrNull()
}

@Composable
fun GymApp(api: Api, repo: Repo) {
    // Si ya hay sesión guardada se entra directo, sin esperar al servidor: así funciona sin señal.
    var user by remember { mutableStateOf(api.savedUser?.takeIf { api.hasSession }) }
    var nav by remember { mutableStateOf(Nav(Tab.HOME, emptyList())) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(user?.id) {
        val u = user ?: return@LaunchedEffect
        repo.open(u.id)
        // Actualiza el usuario en segundo plano; si la sesión venció, vuelve al login (los datos quedan).
        try {
            user = api.me()
        } catch (e: ApiException) {
            if (e.code == 401) { api.clearSession(); user = null }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val u = user
        when {
            u == null -> LoginScreen(api) { user = it }
            u.mustChangePassword -> ChangePasswordScreen(api, u, forced = true, onBack = null) { user = it }
            else -> {
                val go: (Screen) -> Unit = { nav = Nav(nav.tab, nav.stack + it) }
                val back: () -> Unit = { nav = Nav(nav.tab, nav.stack.dropLast(1)) }
                BackHandler(enabled = nav.stack.isNotEmpty() || nav.tab != Tab.HOME) {
                    nav = if (nav.stack.isNotEmpty()) Nav(nav.tab, nav.stack.dropLast(1)) else Nav(Tab.HOME, emptyList())
                }
                val logout: () -> Unit = {
                    scope.launch {
                        api.logout()
                        repo.close(wipe = true)
                        user = null
                        nav = Nav(Tab.HOME, emptyList())
                    }
                }
                when (val s = nav.current) {
                    is Screen.WorkoutEdit -> WorkoutEditScreen(repo, s.id, onBack = back, go = go)
                    is Screen.RoutineEdit -> RoutineEditScreen(repo, s.id, onBack = back)
                    Screen.Routines -> RoutinesScreen(repo, onBack = back, go = go, onStarted = { nav = Nav(Tab.TRAIN, emptyList()) })
                    Screen.Exercises -> ExercisesScreen(repo, api, onBack = back)
                    Screen.Measurements -> MeasurementsScreen(repo, api, onBack = back)
                    Screen.Settings -> SettingsScreen(api, repo, u, onBack = back, go = go, onLogout = logout, onServerChanged = { repo.close(wipe = false); user = null })
                    Screen.ChangePassword -> ChangePasswordScreen(api, u, forced = false, onBack = back) { user = it; back() }
                    is Screen.ExerciseProgress -> ExerciseProgressScreen(repo, s.id, onBack = back)
                    null -> MainTabs(nav.tab, onTab = { nav = Nav(it, emptyList()) }) {
                        when (nav.tab) {
                            Tab.HOME -> HomeScreen(repo, u, go = go, onTab = { t -> nav = Nav(t, emptyList()) })
                            Tab.TRAIN -> TrainScreen(repo, go = go)
                            Tab.HISTORY -> HistoryScreen(repo, go = go)
                            Tab.PROGRESS -> ProgressScreen(repo, go = go)
                            Tab.MORE -> MoreScreen(repo, u, go = go)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainTabs(tab: Tab, onTab: (Tab) -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(selected = t == tab, onClick = { onTab(t) }, icon = { Text(t.icon) }, label = { Text(t.label) })
                }
            }
        },
    ) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { content() } }
}

/** Estado de la sincronización, para mostrar arriba de las pantallas principales. */
@Composable
fun SyncLine(repo: Repo) {
    val st by repo.status.collectAsState()
    val (text, color) = when (st.state) {
        SyncState.SYNCING -> "Sincronizando…" to MaterialTheme.colorScheme.onSurfaceVariant
        SyncState.OFFLINE -> (if (st.pending > 0) "Sin conexión · ${st.pending} cambios se suben cuando vuelva la señal" else "Sin conexión") to MaterialTheme.colorScheme.onSurfaceVariant
        SyncState.AUTH -> "Tu sesión venció: entrá a Más › Ajustes y volvé a ingresar" to MaterialTheme.colorScheme.error
        SyncState.ERROR -> "Error al sincronizar: ${st.message}" to MaterialTheme.colorScheme.error
        SyncState.OK -> (if (st.pending > 0) "${st.pending} cambios por subir" else "") to MaterialTheme.colorScheme.onSurfaceVariant
    }
    if (text.isNotEmpty()) {
        Text(text, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun MoreScreen(repo: Repo, user: User, go: (Screen) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopAppBar(title = { Text("Más") })
        SyncLine(repo)
        listOf(
            Triple("📋", "Rutinas", Screen.Routines),
            Triple("💪", "Ejercicios", Screen.Exercises),
            Triple("📏", "Medidas corporales", Screen.Measurements),
            Triple("⚙️", "Ajustes y cuenta", Screen.Settings),
        ).forEach { (icon, label, screen) ->
            ListItem(
                headlineContent = { Text(label) },
                leadingContent = { Text(icon, style = MaterialTheme.typography.titleLarge) },
                modifier = Modifier.clickableRow { go(screen) },
            )
            HorizontalDivider()
        }
        Text(
            "${user.displayName} (@${user.username})",
            Modifier.padding(20.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LoginScreen(api: Api, onLoggedIn: (User) -> Unit) {
    var username by remember { mutableStateOf(api.savedUser?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var editServer by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf(api.server) }
    val scope = rememberCoroutineScope()
    val submit = {
        if (!busy && username.isNotBlank() && password.isNotEmpty()) {
            busy = true
            error = null
            scope.launch {
                try {
                    onLoggedIn(api.login(username.trim().lowercase(), password))
                } catch (e: ApiException) {
                    error = e.message
                } finally {
                    busy = false
                }
            }
        }
    }
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp)) {
            Box(contentAlignment = Alignment.Center) { Text("🏋️", style = MaterialTheme.typography.headlineMedium) }
        }
        Spacer(Modifier.height(12.dp))
        Text("Gym Tracker", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Rutinas, entrenamientos y progreso", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = username, onValueChange = { username = it }, label = { Text("Usuario") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it }, label = { Text("Contraseña") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { submit() }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Ingresar")
            }
            Text("La primera vez hace falta conexión. Después la app funciona sin señal.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (editServer) {
                OutlinedTextField(server, { server = it }, label = { Text("Servidor (https)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                Button(enabled = server.startsWith("https://"), onClick = { api.server = server; editServer = false }) { Text("Guardar servidor") }
            }
        }
        TextButton(onClick = { editServer = !editServer }, modifier = Modifier.padding(top = 16.dp)) {
            Text("Servidor: ${api.server.removePrefix("https://")}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ChangePasswordScreen(api: Api, user: User, forced: Boolean, onBack: (() -> Unit)?, onDone: (User) -> Unit) {
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (forced) "Elegí tu contraseña" else "Cambiar contraseña") },
            navigationIcon = { if (onBack != null) TextButton(onClick = onBack) { Text("‹ Volver") } })
    }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (forced) Text("${user.displayName}: tu contraseña es temporal. Elegí una nueva para continuar.")
            Text("Mínimo 10 caracteres, con letras y números, y que no contenga tu usuario.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            val pw = PasswordVisualTransformation()
            OutlinedTextField(current, { current = it }, label = { Text("Contraseña actual") }, singleLine = true, visualTransformation = pw, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(new, { new = it }, label = { Text("Nueva contraseña") }, singleLine = true, visualTransformation = pw, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(repeat, { repeat = it }, label = { Text("Repetir la nueva") }, singleLine = true, visualTransformation = pw, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                onClick = {
                    if (new != repeat) { error = "Las contraseñas nuevas no coinciden"; return@Button }
                    busy = true
                    error = null
                    scope.launch {
                        try { onDone(api.changePassword(current, new)) } catch (e: ApiException) { error = e.message } finally { busy = false }
                    }
                },
            ) { Text("Guardar") }
        }
    }
}

@Composable
private fun SettingsScreen(api: Api, repo: Repo, user: User, onBack: () -> Unit, go: (Screen) -> Unit, onLogout: () -> Unit, onServerChanged: () -> Unit) {
    val st by repo.status.collectAsState()
    var confirmLogout by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf(api.server) }
    Scaffold(topBar = { TopAppBar(title = { Text("Ajustes") }, navigationIcon = { TextButton(onClick = onBack) { Text("‹ Volver") } }) }) { pad ->
        Column(Modifier.padding(pad).padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("${user.displayName} (@${user.username})", style = MaterialTheme.typography.titleMedium)
            if (st.state == SyncState.AUTH) {
                Text("Tu sesión venció. Volvé a ingresar: los cambios sin subir se conservan.", color = MaterialTheme.colorScheme.error)
                Button(onClick = { api.clearSession(); onServerChanged() }, modifier = Modifier.fillMaxWidth()) { Text("Ingresar de nuevo") }
            }
            OutlinedButton(onClick = { go(Screen.ChangePassword) }, modifier = Modifier.fillMaxWidth()) { Text("Cambiar contraseña") }
            OutlinedButton(onClick = { repo.requestSync(0) }, modifier = Modifier.fillMaxWidth()) { Text("Sincronizar ahora") }
            OutlinedButton(onClick = { repo.resync() }, modifier = Modifier.fillMaxWidth()) { Text("Volver a bajar todo del servidor") }
            OutlinedButton(onClick = { confirmLogout = true }, modifier = Modifier.fillMaxWidth()) { Text("Cerrar sesión") }
            Text(
                when {
                    st.pending > 0 -> "${st.pending} cambios esperando para subirse al servidor."
                    st.lastOk > 0 -> "Todo sincronizado."
                    else -> "Todavía no se sincronizó."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Text("Servidor", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(server, { server = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            Button(
                enabled = server.startsWith("https://") && server.trimEnd('/') != api.server,
                onClick = { api.server = server; api.clearSession(); onServerChanged() },
            ) { Text("Cambiar servidor") }
            Spacer(Modifier.height(16.dp))
            Text("App ${BuildConfig.VERSION_NAME}" + api.savedMeta.version.let { if (it.isNotBlank()) " · servidor $it" else "" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (confirmLogout) {
        Confirm(
            title = "Cerrar sesión",
            text = if (st.pending > 0) "Hay ${st.pending} cambios sin subir: si cerrás sesión ahora se pierden. Conectate a internet y esperá a que se sincronice." else "Se borran los datos guardados en este teléfono (siguen en el servidor).",
            confirm = if (st.pending > 0) "Cerrar igual" else "Cerrar sesión",
            onConfirm = onLogout,
            onDismiss = { confirmLogout = false },
        )
    }
}
