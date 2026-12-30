package br.com.mundomagia.app

import android.opengl.GLES11Ext
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.google.ar.core.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Original small OpenGL renderer: camera texture + world-anchored geometric crystals. */
class SpatialRenderer(
    private val getSession: () -> Session?,
    private val rotation: () -> Int,
    private val status: (String) -> Unit,
    private val tracked: (Int) -> Unit,
    private val fail: (String) -> Unit,
) : GLSurfaceView.Renderer {
    private val anchors=mutableListOf<Anchor>()
    private val pending=AtomicReference<Pair<Float,Float>?>(null)
    val clearRequested=AtomicBoolean(false)
    private val needsTexture=AtomicBoolean(true)
    private var texture=0;private var cameraProgram=0;private var crystalProgram=0
    private var width=1;private var height=1
    private var previousStatus=""
    private val trackedCount = AtomicInteger(0)
    fun countTrackedAnchors(): Int = trackedCount.get()
    private var failed=false
    private fun buffer(v:FloatArray):FloatBuffer=ByteBuffer.allocateDirect(v.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply{put(v);position(0)}
    private val quad=buffer(floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f))
    private val uv=buffer(FloatArray(8))
    // Octahedron centered above its detected surface, 16 cm high.
    private val crystal=buffer(floatArrayOf(
        0f,.16f,0f, .06f,.08f,0f, 0f,.08f,.06f,
        0f,.16f,0f, 0f,.08f,.06f,-.06f,.08f,0f,
        0f,.16f,0f,-.06f,.08f,0f,0f,.08f,-.06f,
        0f,.16f,0f,0f,.08f,-.06f,.06f,.08f,0f,
        0f,0f,0f,0f,.08f,.06f,.06f,.08f,0f,
        0f,0f,0f,-.06f,.08f,0f,0f,.08f,.06f,
        0f,0f,0f,0f,.08f,-.06f,-.06f,.08f,0f,
        0f,0f,0f,.06f,.08f,0f,0f,.08f,-.06f))
    fun tap(x:Float,y:Float){pending.set(x to y)}
    fun resetTexture(){needsTexture.set(true)}
    fun releaseAnchors(){anchors.forEach{runCatching{it.detach()}};anchors.clear();pending.set(null);previousStatus="";showTracked(0)}
    private fun showTracked(count: Int) {
        if (trackedCount.getAndSet(count) != count) tracked(count)
    }
    private fun notify(message:String){if(message!=previousStatus){previousStatus=message;status(message)}}
    private fun shader(type:Int,src:String):Int{
        val id=glCreateShader(type);glShaderSource(id,src);glCompileShader(id)
        val ok=IntArray(1);glGetShaderiv(id,GL_COMPILE_STATUS,ok,0);check(ok[0]!=0);return id
    }
    private fun program(vertex:String,fragment:String):Int{
        val v=shader(GL_VERTEX_SHADER,vertex);val f=shader(GL_FRAGMENT_SHADER,fragment);val p=glCreateProgram();glAttachShader(p,v);glAttachShader(p,f);glLinkProgram(p)
        val ok=IntArray(1);glGetProgramiv(p,GL_LINK_STATUS,ok,0);glDeleteShader(v);glDeleteShader(f);check(ok[0]!=0);return p
    }
    override fun onSurfaceCreated(gl:GL10?,config:EGLConfig?){
        try{
            val ids=IntArray(1);glGenTextures(1,ids,0);texture=ids[0];glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture)
            glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_MIN_FILTER,GL_LINEAR);glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_MAG_FILTER,GL_LINEAR)
            glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE)
            cameraProgram=program("attribute vec2 aPosition; attribute vec2 aUv; varying vec2 vUv; void main(){gl_Position=vec4(aPosition,0.0,1.0);vUv=aUv;}","#extension GL_OES_EGL_image_external : require\nprecision mediump float; uniform samplerExternalOES camera; varying vec2 vUv; void main(){gl_FragColor=texture2D(camera,vUv);}")
            crystalProgram=program("attribute vec3 vertex;uniform mat4 mvp;void main(){gl_Position=mvp*vec4(vertex,1.0);}","precision mediump float;void main(){gl_FragColor=vec4(0.9,0.72,0.22,1.0);}")
            needsTexture.set(true);glClearColor(0f,0f,0f,1f)
        }catch(_:Exception){failed=true;fail("Os cristais não abriram.")}
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int){width=w.coerceAtLeast(1);height=h.coerceAtLeast(1);glViewport(0,0,width,height)}
    override fun onDrawFrame(gl:GL10?){
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        if(failed)return
        val session=getSession()?:return
        try{
            if(needsTexture.getAndSet(false))session.setCameraTextureName(texture)
            session.setDisplayGeometry(rotation(),width,height)
            val frame=session.update();val camera=frame.camera
            if(frame.timestamp!=0L){
                quad.position(0);uv.position(0);frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES,quad,Coordinates2d.TEXTURE_NORMALIZED,uv)
                glDisable(GL_DEPTH_TEST);glDepthMask(false);glUseProgram(cameraProgram)
                val p=glGetAttribLocation(cameraProgram,"aPosition");val u=glGetAttribLocation(cameraProgram,"aUv")
                glActiveTexture(GL_TEXTURE0);glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,texture);glUniform1i(glGetUniformLocation(cameraProgram,"camera"),0)
                quad.position(0);uv.position(0);glVertexAttribPointer(p,2,GL_FLOAT,false,0,quad);glVertexAttribPointer(u,2,GL_FLOAT,false,0,uv)
                glEnableVertexAttribArray(p);glEnableVertexAttribArray(u);glDrawArrays(GL_TRIANGLE_STRIP,0,4);glDisableVertexAttribArray(p);glDisableVertexAttribArray(u);glDepthMask(true)
            }
            if(clearRequested.getAndSet(false))releaseAnchors()
            if(camera.trackingState!=TrackingState.TRACKING){pending.set(null);showTracked(0);notify("Procurando um lugar. Fique parado e mexa o celular devagar.");return}
            val tap=pending.getAndSet(null)
            if(tap!=null&&anchors.size<5){
                val hit=frame.hitTest(tap.first,tap.second).firstOrNull{h->val plane=h.trackable as? Plane;plane!=null&&plane.trackingState==TrackingState.TRACKING&&plane.isPoseInPolygon(h.hitPose)}
                if(hit!=null)anchors.add(hit.createAnchor())
            }
            val stopped=anchors.filter{it.trackingState==TrackingState.STOPPED};stopped.forEach{it.detach()};anchors.removeAll(stopped.toSet())
            notify(if(anchors.size>=3)"Você colocou "+anchors.size+" cristais! Toque em Terminar a missão." else "Toque no chão ou na mesa. Cristais: "+anchors.size+" de 3.")
            val projection=FloatArray(16);val view=FloatArray(16);val pv=FloatArray(16)
            camera.getProjectionMatrix(projection,0,.05f,50f);camera.getViewMatrix(view,0);Matrix.multiplyMM(pv,0,projection,0,view,0)
            glEnable(GL_DEPTH_TEST);glUseProgram(crystalProgram);val vertex=glGetAttribLocation(crystalProgram,"vertex");val uniform=glGetUniformLocation(crystalProgram,"mvp")
            crystal.position(0);glVertexAttribPointer(vertex,3,GL_FLOAT,false,0,crystal);glEnableVertexAttribArray(vertex)
            val visible = anchors.filter { it.trackingState == TrackingState.TRACKING }
            for(anchor in visible){
                val model=FloatArray(16);val mvp=FloatArray(16);anchor.pose.toMatrix(model,0);Matrix.multiplyMM(mvp,0,pv,0,model,0);glUniformMatrix4fv(uniform,1,false,mvp,0);glDrawArrays(GL_TRIANGLES,0,24)
            }
            glDisableVertexAttribArray(vertex)
            showTracked(visible.size)
        }catch(_:Exception){failed=true;fail("Os cristais foram embora.")}
    }
}
