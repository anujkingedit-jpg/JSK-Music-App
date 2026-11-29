package app.jskmusic

import android.app.Application
import android.content.Context
import app.jskmusic.data.LibraryStore
import app.jskmusic.data.MusicApi
import app.jskmusic.playback.PlayerController

/** Manual dependency holder — no DI framework needed for an app this size. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val api: MusicApi by lazy { MusicApi(appContext.cacheDir) }
    val library: LibraryStore by lazy { LibraryStore(appContext) }
    val player: PlayerController by lazy { PlayerController(appContext, api, library) }
}

class JskApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
