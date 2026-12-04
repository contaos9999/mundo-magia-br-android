package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.NativeMatterSceneTarget

/** The default build has no embedded SDK and cannot simulate native device control. */
@Suppress("UNUSED_PARAMETER")
internal object NativeMatterSceneBridge{
    fun available()=false
    fun read(context:Context,target:NativeMatterSceneTarget,allowed:()->Boolean):Boolean?=null
    fun write(context:Context,target:NativeMatterSceneTarget,on:Boolean,allowed:()->Boolean):Boolean=false
}
