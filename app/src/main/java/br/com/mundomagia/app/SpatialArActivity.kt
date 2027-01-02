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
    private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){ok->security=null;if(ok){label.setText(R.string.ar_ready);if(!isFinishing&&!isDestroyed)MagicNativeVisuals.acknowledge(this,"Câmera autorizada","Toque de novo em Ligar a câmera.")} else fallback("A câmera ficou desligada.")}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        label=TextView(this).apply{MagicNativeVisuals.label(this,16f);setText(R.string.ar_start)}
        val finishMission = Button(this).apply {
            setText(R.string.ar_finish)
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
            visibility=android.view.View.GONE;keepScreenOn=true
            setEGLContextClientVersion(2);preserveEGLContextOnPause=true;setRenderer(renderer)
            renderMode=GLSurfaceView.RENDERMODE_CONTINUOUSLY
            setOnTouchListener{v,e->if(e.action==MotionEvent.ACTION_UP){renderer.tap(e.x,e.y);v.performClick()};true}
        }
        val open=Button(this).apply{
            setText(R.string.ar_open)
            setOnClickListener{
                val requested=authority.securityContext()
                lifecycleScope.launch{
                    try{
                        val loaded=LocalPreferencesStore(this@SpatialArActivity).read()
                        if(!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)||authority.decisionForLocalContext(requested)!=PolicyDecision.LOCAL_ONLY)return@launch
                        settings=loaded
                        security=requested
                        if(permitted())startAr() else fallback("A câmera está desligada nas preferências.")
                    }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){fallback("Não consegui ler as preferências.")}
                }
            }
        }
        val clear=Button(this).apply{setText(R.string.ar_clear);setOnClickListener{renderer.clearRequested.set(true)}}
        val words=ScrollView(this).apply{isFillViewport=true;addView(label)}
        val exit=Button(this).apply{setText(R.string.ar_back);setOnClickListener{finish()}}
        val bar=LinearLayout(this)
        fun arrange(){
            val wide=resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE
            // Lying down there is little height: the buttons go side by side and the camera keeps its place.
            bar.orientation=if(wide)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            listOf(clear,finishMission,exit).forEach{it.layoutParams=if(wide)LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f) else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT)}
            words.layoutParams=LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,MagicNativeVisuals.dp(this,if(wide)56 else 112))
        }
        rearrange=::arrange
        setContentView(LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            background=MagicNativeVisuals.panel(this@SpatialArActivity)
            listOf(open,clear,finishMission,exit).forEach{MagicNativeVisuals.button(it)}
            addView(words)
            addView(open);addView(surface,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1f))
            listOf(clear,finishMission,exit).forEach(bar::addView)
            addView(bar,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT))
            // Recent Android draws the app behind the system bars.
            val edge=MagicNativeVisuals.dp(this@SpatialArActivity,8)
            setOnApplyWindowInsetsListener{view,insets->
                val bars=insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                view.setPadding(bars.left+edge,bars.top+edge,bars.right+edge,bars.bottom+edge);insets
            }
        })
        arrange()
    }
    private var rearrange:()->Unit={}
    /** Turning the phone keeps the mission and its crystals. */
    override fun onConfigurationChanged(newConfig:android.content.res.Configuration){super.onConfigurationChanged(newConfig);rearrange()}
    private fun startAr(){
        if(running||isFinishing)return
        if(!permitted()){fallback("Não deu para abrir os cristais.");return}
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
                    fallback("Não consegui saber se este celular mostra cristais.")
                    return
                }
                label.setText(R.string.ar_wait)
                surface.postDelayed({
                    if (permitted()&&lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) startAr()
                }, 250)
                return
            }
            compatibilityStarted = null
            if(!availability.isSupported){fallback("Este celular não mostra os cristais.");return}
            if(session==null){
                if(ArCoreApk.getInstance().requestInstall(this,!requestedInstall)==ArCoreApk.InstallStatus.INSTALL_REQUESTED){requestedInstall=true;return}
                val s=Session(this)
                s.configure(Config(s).apply{planeFindingMode=Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL;cloudAnchorMode=Config.CloudAnchorMode.DISABLED;geospatialMode=Config.GeospatialMode.DISABLED;updateMode=Config.UpdateMode.LATEST_CAMERA_IMAGE})
                session=s
            }
            check(capturePermitted());session!!.resume();running=true;renderer.resetTexture();surface.visibility=android.view.View.VISIBLE;surface.onResume()
        }catch(_:Exception){fallback("Os cristais não abriram.")}
    }
    private fun fallback(reason:String){if(isFinishing)return;setResult(Activity.RESULT_CANCELED,android.content.Intent().putExtra("mmbr.ar.fallback",reason+" A caça aos símbolos funciona sem câmera."));finish()}
    override fun onPause(){
        authority.revokeAll();security=null
        if(running){running=false;surface.onPause();surface.visibility=android.view.View.GONE;renderer.releaseAnchors();runCatching{session?.pause()}}
        super.onPause()
    }
    override fun onDestroy(){runCatching{session?.close()};session=null;super.onDestroy()}
}
