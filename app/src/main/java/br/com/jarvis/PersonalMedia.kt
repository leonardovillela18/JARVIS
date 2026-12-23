package br.com.jarvis

import android.content.ComponentName
import android.content.Intent
import android.location.*
import android.media.*
import android.media.session.*
import android.net.Uri
import android.os.*
import br.com.jarvis.communication.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.coroutines.resume

internal suspend fun destination(app:JarvisApplication, text:String, prefs:Map<String,String>):Intent {
    val profile=app.organizer.profile.values.first()
    val target=when {
        "youtube" in text -> {
            val query=text.substringBefore(" no youtube").removePrefix("pesquise ").removePrefix("busque ").removePrefix("videos sobre ")
            prefs["video:"+query.removePrefix("abra ")]?.takeIf { Uri.parse(it).host in setOf("youtu.be","www.youtube.com","youtube.com") && it.startsWith("https://") }
                ?: "https://www.youtube.com/results?search_query="+Uri.encode(query)
        }
        text=="abra o spotify" || text=="coloque uma musica" -> return requireNotNull(app.packageManager.getLaunchIntentForPackage("com.spotify.music"))
        text=="abra minhas musicas curtidas" -> "spotify:collection:tracks"
        "playlist" in text || "spotify" in text -> {
            val name=text.substringBefore(" no spotify").removePrefix("pesquise ").removePrefix("toque minha playlist ").removePrefix("toque uma playlist para ").removePrefix("coloque minha playlist para ")
            val id=prefs["playlist:$name"]
            if(id!=null && id.matches(Regex("[a-zA-Z0-9]{22}"))) "https://open.spotify.com/playlist/$id"
            else "https://open.spotify.com/search/"+Uri.encode(name)
        }
        text.endsWith(" perto de mim") || text.endsWith(" proximo") ->
            "https://www.google.com/maps/search/?api=1&query="+Uri.encode(text.removePrefix("encontre ").removePrefix("procure "))
        else -> {
            val name=text.substringBefore(" no waze").removePrefix("abra a rota para ").removePrefix("me leve para ").removePrefix("meu ").removePrefix("a ")
            val address=profile["destino $name"]?:profile[when(name){"casa"->"endereco residencial";"trabalho"->"endereco profissional";else->name}]
                ?: error("Destino não cadastrado")
            if(text.endsWith(" no waze"))"https://waze.com/ul?q="+Uri.encode(address)+"&navigate=yes"
            else "https://www.google.com/maps/dir/?api=1&destination="+Uri.encode(address)
        }
    }
    val intent=Intent(Intent.ACTION_VIEW,Uri.parse(target))
    if(text.endsWith(" no waze") && app.packageManager.getLaunchIntentForPackage("com.waze")!=null)intent.setPackage("com.waze")
    return intent
}

internal fun media(app:JarvisApplication,text:String):String {
    if(text=="dispositivos de audio")return app.getSystemService(AudioManager::class.java)
        .getDevices(AudioManager.GET_DEVICES_OUTPUTS).joinToString { it.productName }.ifEmpty { "Sem saídas disponíveis." }
    val sessions=app.getSystemService(MediaSessionManager::class.java)
        .getActiveSessions(ComponentName(app, InboxService::class.java))
        .filter { when { "spotify" in text -> it.packageName=="com.spotify.music"
            "video" in text -> it.packageName=="com.google.android.youtube"
            else -> true } }
    val player=sessions.singleOrNull() ?: return "Nenhuma sessão única disponível. Confira o aplicativo e o acesso às notificações."
    val state=player.playbackState ?: return "Sem estado de reprodução."
    val operation=when(text) {
        "pause o spotify","pause o video" -> PlaybackState.ACTION_PAUSE
        "retome o spotify","retome o video" -> PlaybackState.ACTION_PLAY
        "passe para a proxima" -> PlaybackState.ACTION_SKIP_TO_NEXT
        "volte a musica anterior" -> PlaybackState.ACTION_SKIP_TO_PREVIOUS
        "avance o video","volte o video" -> PlaybackState.ACTION_SEEK_TO
        else -> {
            val metadata=player.metadata
            return listOfNotNull(metadata?.getString(MediaMetadata.METADATA_KEY_TITLE),
                metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
                state.position.takeIf { it>=0 }?.let { "Posição informada ${it/1000} s" }).joinToString(" • ").ifEmpty { "Metadados indisponíveis." }
        }
    }
    if(state.actions and operation==0L)return "A sessão não oferece essa ação."
    with(player.transportControls) {
        when(operation) {
            PlaybackState.ACTION_PAUSE -> pause()
            PlaybackState.ACTION_PLAY -> play()
            PlaybackState.ACTION_SKIP_TO_NEXT -> skipToNext()
            PlaybackState.ACTION_SKIP_TO_PREVIOUS -> skipToPrevious()
            else -> seekTo((state.position+if(text.startsWith("avance"))10000 else -10000).coerceAtLeast(0))
        }
    }
    return "Comando solicitado ao reprodutor."
}

@Suppress("DEPRECATION","MissingPermission")
internal suspend fun locate(app:JarvisApplication):String {
    if(!app.toolForeground || !app.unlocked() || app.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)!=android.content.pm.PackageManager.PERMISSION_GRANTED)
        return "Permita localização aproximada em Integrações."
    val manager=app.getSystemService(LocationManager::class.java)
    val provider=LocationManager.NETWORK_PROVIDER
    if(!manager.isProviderEnabled(provider))return "Localização por rede indisponível."
    val point=withTimeoutOrNull(10000) {
        suspendCancellableCoroutine<Location> { continuation ->
            val listener=object:LocationListener {
                override fun onLocationChanged(location:Location) {
                    manager.removeUpdates(this)
                    if(continuation.isActive)continuation.resume(location)
                }
                @Suppress("OVERRIDE_DEPRECATION")
                override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?) {}
                override fun onProviderEnabled(provider:String) {}
                override fun onProviderDisabled(provider:String) {}
            }
            manager.requestSingleUpdate(provider,listener,Looper.getMainLooper())
            continuation.invokeOnCancellation { manager.removeUpdates(listener) }
        }
    } ?: return "Sem localização atual."
    check(app.toolForeground && app.unlocked())
    val street=if(Geocoder.isPresent()) Geocoder(app).getFromLocation(point.latitude,point.longitude,1)?.firstOrNull()?.getAddressLine(0) else null
    return "Localização aproximada • "+(street?:"${point.latitude}, ${point.longitude}")+" • margem ${point.accuracy.toInt()} m"
}

@Suppress("DEPRECATION")
internal fun distance(app:JarvisApplication, places:List<String>):String {
    check(app.toolForeground && app.unlocked())
    if(!Geocoder.isPresent())return "Geocodificação indisponível."
    val points=places.map { Geocoder(app).getFromLocationName(it,2)?.singleOrNull()
        ?:return "Local ausente ou ambíguo. Informe endereço e cidade." }
    val output=FloatArray(1)
    Location.distanceBetween(points[0].latitude,points[0].longitude,points[1].latitude,points[1].longitude,output)
    return "Distância aproximada em linha reta • %.1f km. Sem tempo de trânsito.".format(output[0]/1000)
}
