package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.NativeMatterSceneTarget
import br.com.mundomagia.domain.NativeMatterSceneAdmission

/** The default build has no embedded SDK and cannot simulate native device control. */
@Suppress("UNUSED_PARAMETER")
internal object NativeMatterSceneBridge{
    fun available()=false
    fun read(context:Context,target:NativeMatterSceneTarget,gate:NativeMatterSceneAdmission,allowed:()->Boolean):Boolean?=null
    fun write(context:Context,target:NativeMatterSceneTarget,on:Boolean,gate:NativeMatterSceneAdmission,allowed:()->Boolean):Boolean=false
}
