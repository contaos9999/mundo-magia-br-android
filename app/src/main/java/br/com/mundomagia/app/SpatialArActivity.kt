package br.com.mundomagia.app

import android.Manifest
import android.app.Activity
import android.os.SystemClock
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.MotionEvent
import android.widget.*
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.google.ar.core.*
import br.com.mundomagia.domain.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** Optional ARCore, local world tracking only. No cloud anchors, recording or geospatial API. */
class SpatialArActivity:ComponentActivity(){
    @Volatile private var session:Session?=null
    @Volatile private var running=false
    private var requestedInstall=false
    private var permissionRequested=false
    private var compatibilityStarted: Long? = null
    private lateinit var surface:GLSurfaceView
    private lateinit var renderer:SpatialRenderer
    private lateinit var label:TextView
    private val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    @Volatile private var security:SecurityContext?=null
    @Volatile private var settings:LocalPreferences?=null
    private fun permitted()=authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY&&authority.settingsPolicy(PreferencesSchema.VERSION,settings).motion
    private fun capturePermitted()=authority.cameraAccessAllowed(security,
        authority.settingsPolicy(PreferencesSchema.VERSION,settings).motion,
        checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED,
        lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){ok->security=null;if(ok){label.text="Permissão concedida. Toque novamente em Abrir AR.";if(!isFinishing&&!isDestroyed)MagicNativeVisuals.acknowledge(this,"Câmera autorizada","Toque novamente em Abrir AR para iniciar a missão espacial.")} else fallback("Câmera recusada.")}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        label=TextView(this).apply{MagicNativeVisuals.label(this,16f);text="Aponte para uma superfície livre. Toque para fixar um objeto. Permaneça parado."}
        val finishMission = Button(this).apply {
            text = "Concluir missão espacial"
            isEnabled = false
            setOnClickListener {
                if (running && capturePermitted() && renderer.countTrackedAnchors() >= 3) {
                    setResult(Activity.RESULT_OK)
                    finish()
                }
            }
        }
        renderer = SpatialRenderer(
            { if (running && capturePermitted()) session else null },
            { display?.rotation ?: 0 },
            { message -> runOnUiThread { if (!isFinishing) label.text = message } },
            { count -> runOnUiThread {
                finishMission.isEnabled = running && capturePermitted() && count >= 3 && renderer.countTrackedAnchors() >= 3
            } },
            { message -> runOnUiThread { fallback(message) } },
        )
        surface=GLSurfaceView(this).apply{
            visibility=android.view.View.GONE
            setEGLContextClientVersion(2);preserveEGLContextOnPause=true;setRenderer(renderer)
            renderMode=GLSurfaceView.RENDERMODE_CONTINUOUSLY
            setOnTouchListener{v,e->if(e.action==MotionEvent.ACTION_UP){renderer.tap(e.x,e.y);v.performClick()};true}
        }
        val open=Button(this).apply{
            text="Abrir AR local"
            setOnClickListener{
                val requested=authority.securityContext()
                lifecycleScope.launch{
                    try{
                        val loaded=LocalPreferencesStore(this@SpatialArActivity).read()
                        if(!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)||authority.decisionForLocalContext(requested)!=PolicyDecision.LOCAL_ONLY)return@launch
                        settings=loaded
                        security=requested
                        if(permitted())startAr() else fallback("Política de movimento não autoriza AR.")
                    }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){fallback("Preferências locais indisponíveis.")}
                }
            }
        }
        val clear=Button(this).apply{text="Remover objetos";setOnClickListener{renderer.clearRequested.set(true)}}
        val exit=Button(this).apply{text="Voltar ao modo 2D";setOnClickListener{finish()}}
        setContentView(LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            background=MagicNativeVisuals.panel(this@SpatialArActivity)
            listOf(open,clear,finishMission,exit).forEach{MagicNativeVisuals.button(it)}
            addView(ScrollView(this@SpatialArActivity).apply{isFillViewport=true;addView(label)},LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,MagicNativeVisuals.dp(this@SpatialArActivity,112)))
            addView(open);addView(surface,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f));addView(clear);addView(finishMission);addView(exit)
        })
    }
    private fun startAr(){
        if(running||isFinishing)return
        if(!permitted()){fallback("Contexto AR indisponível.");return}
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            if(!permissionRequested){permissionRequested=true;permission.launch(Manifest.permission.CAMERA)}
            return
        }
        try{
            val availability=ArCoreApk.getInstance().checkAvailability(this)
            if (availability.isTransient) {
                val now = SystemClock.elapsedRealtime()
                val started = compatibilityStarted ?: now.also { compatibilityStarted = it }
                if (now - started >= 5000) {
                    fallback("Compatibilidade AR não confirmada.")
                    return
                }
                label.text = "Verificando compatibilidade AR."
                surface.postDelayed({
                    if (permitted()&&lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) startAr()
                }, 250)
                return
            }
            compatibilityStarted = null
            if(!availability.isSupported){fallback("ARCore não suportado.");return}
            if(session==null){
                if(ArCoreApk.getInstance().requestInstall(this,!requestedInstall)==ArCoreApk.InstallStatus.INSTALL_REQUESTED){requestedInstall=true;return}
                val s=Session(this)
                s.configure(Config(s).apply{planeFindingMode=Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL;cloudAnchorMode=Config.CloudAnchorMode.DISABLED;geospatialMode=Config.GeospatialMode.DISABLED;updateMode=Config.UpdateMode.LATEST_CAMERA_IMAGE})
                session=s
            }
            check(capturePermitted());session!!.resume();running=true;renderer.resetTexture();surface.visibility=android.view.View.VISIBLE;surface.onResume()
        }catch(_:Exception){fallback("AR espacial indisponível.")}
    }
    private fun fallback(reason:String){if(isFinishing)return;setResult(Activity.RESULT_CANCELED,android.content.Intent().putExtra("mmbr.ar.fallback",reason+" O modo 2D continua disponível."));finish()}
    override fun onPause(){
        authority.revokeAll();security=null
        if(running){running=false;surface.onPause();surface.visibility=android.view.View.GONE;renderer.releaseAnchors();runCatching{session?.pause()}}
        super.onPause()
    }
    override fun onDestroy(){runCatching{session?.close()};session=null;super.onDestroy()}
}
