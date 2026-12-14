package br.com.mundomagia.app

import androidx.activity.ComponentActivity
import br.com.mundomagia.domain.*
import com.google.home.*
import com.google.home.matter.standard.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first

/** Compiled only against the operator-supplied authenticated SDK repository. */
fun createNativeHomeLightAccess(activity:ComponentActivity):NativeHomeLightAccess{
    val registry=FactoryRegistry(types=listOf(OnOffLightDevice,DimmableLightDevice,ColorTemperatureLightDevice,ExtendedColorLightDevice),traits=listOf(OnOff,LevelControl))
    val client=Home.getClient(activity.applicationContext,homeConfig=HomeConfig(coroutineContext=Dispatchers.IO,factoryRegistry=registry,homePlatformScope=HomeConfig.HomePlatformScope.HOME_PLATFORM_SCOPE_VERSION_1))
    client.registerActivityResultCallerForPermissions(activity)
    return object:NativeHomeLightAccess{
        private suspend fun permitted()=client.hasPermissions().first{it!=PermissionsState.PERMISSIONS_STATE_UNINITIALIZED}==PermissionsState.GRANTED
        override suspend fun requestAccess()=client.requestPermissions(ForcePermissionFlow.FORCE_LAUNCH).status==PermissionsResultStatus.SUCCESS
        private suspend fun lightDevices():List<HomeDevice>{
            if(!permitted())return emptyList()
            return client.devices().list().filter{it.has(OnOffLightDevice)||it.has(DimmableLightDevice)||it.has(ColorTemperatureLightDevice)||it.has(ExtendedColorLightDevice)}.take(100)
        }
        override suspend fun discover()=lightDevices().map{NativeHomeLight(it.id.id,it.name)}
        private suspend fun traits(id:String):Pair<OnOff,LevelControl?>?{
            val device=lightDevices().singleOrNull{it.id.id==id}?:return null
            val types=device.types().first().filter{it is OnOffLightDevice||it is DimmableLightDevice||it is ColorTemperatureLightDevice||it is ExtendedColorLightDevice}
            val candidates=types.mapNotNull{type->
                val on=type.traits().filterIsInstance<OnOff>().singleOrNull()?:return@mapNotNull null
                on to type.traits().filterIsInstance<LevelControl>().singleOrNull()
            }
            return candidates.singleOrNull()
        }
        override suspend fun read(id:String):NativeLightState?{
            val (on,level)=traits(id)?:return null
            on.forceRead();level?.forceRead()
            val (freshOn,freshLevel)=traits(id)?:return null
            return NativeLightState(freshOn.onOff,freshLevel?.currentLevel?.toInt(),freshLevel!=null)
        }
        override suspend fun send(id:String,command:NativeLightCommand,level:Int?):Boolean{
            val (on,brightness)=traits(id)?:return false
            when(command){
                NativeLightCommand.READ->return false
                NativeLightCommand.ON->{if(!on.supports(OnOff.Command.On))return false;on.on()}
                NativeLightCommand.OFF->{if(!on.supports(OnOff.Command.Off))return false;on.off()}
                NativeLightCommand.LEVEL->{
                    if(brightness==null||level !in 1..254||on.onOff!=true||!brightness.supports(LevelControl.Command.MoveToLevel))return false
                    brightness.moveToLevel(level=checkNotNull(level).toUByte(),transitionTime=null,optionsMask=LevelControlTrait.OptionsBitmap(),optionsOverride=LevelControlTrait.OptionsBitmap())
                }
            }
            return true
        }
    }
}
