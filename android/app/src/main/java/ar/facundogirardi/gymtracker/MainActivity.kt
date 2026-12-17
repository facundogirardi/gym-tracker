package ar.facundogirardi.gymtracker

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ar.facundogirardi.gymtracker.data.Api
import ar.facundogirardi.gymtracker.data.Repo
import ar.facundogirardi.gymtracker.ui.GymApp
import ar.facundogirardi.gymtracker.ui.GymTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val s = Services.get(applicationContext)
        setContent { GymTheme { GymApp(s.api, s.repo) } }
    }

    override fun onStart() {
        super.onStart()
        // Al volver a la app, sube lo pendiente y baja lo que se cargó desde la web.
        Services.get(applicationContext).repo.requestSync(300)
    }
}

/** Una sola instancia del cliente y de los datos por proceso. */
class Services private constructor(ctx: Context) {
    val api = Api(ctx)
    val repo = Repo(ctx, api)

    companion object {
        @Volatile private var instance: Services? = null
        fun get(ctx: Context): Services = instance ?: synchronized(this) { instance ?: Services(ctx.applicationContext).also { instance = it } }
    }
}
