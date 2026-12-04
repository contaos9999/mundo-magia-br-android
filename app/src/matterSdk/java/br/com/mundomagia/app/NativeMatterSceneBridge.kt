package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.NativeMatterSceneTarget

/** Optional JNI provider. Never substitutes a different transport for a failed native command. */
internal object NativeMatterSceneBridge{
    fun available()=true
    fun read(context:Context,target:NativeMatterSceneTarget,allowed:()->Boolean):Boolean?{
        if(!allowed())return null
        val r=EmbeddedMatterFabric.lightForScene(context,target,NativeMatterLight.Action.READ,allowed)
        return r.on.takeIf{r.state==NativeMatterLight.State.REPORTED&&allowed()}
    }
    fun write(context:Context,target:NativeMatterSceneTarget,on:Boolean,allowed:()->Boolean):Boolean{
        if(!allowed())return false
        val action=if(on)NativeMatterLight.Action.ON else NativeMatterLight.Action.OFF
        val r=EmbeddedMatterFabric.lightForScene(context,target,action,allowed)
        return r.state==NativeMatterLight.State.ACKNOWLEDGED&&r.on==on&&allowed()
    }
}
