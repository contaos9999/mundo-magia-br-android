package br.com.mundomagia.domain

/** A scene binds to one exact local fabric, operational node and light endpoint. */
class NativeMatterSceneTarget private constructor(val fabric:String,val node:Long,val endpoint:Int){
    companion object {
        private val fabricPattern=Regex("matter-fabric:[1-9a-f][0-9a-f]{0,15}")
        private val resourcePattern=Regex("[1-9][0-9]{0,18}/[1-9][0-9]{0,4}")
        fun fabricReference(compressedId:Long):String{
            require(compressedId!=0L)
            return "matter-fabric:"+java.lang.Long.toUnsignedString(compressedId,16)
        }
        fun parse(fabric:String,resource:String):NativeMatterSceneTarget?{
            if(!fabricPattern.matches(fabric)||!resourcePattern.matches(resource))return null
            val node=resource.substringBefore('/').toLongOrNull()?:return null
            val endpoint=resource.substringAfter('/').toIntOrNull()?:return null
            if(node<=0||endpoint !in 1..65534)return null
            return NativeMatterSceneTarget(fabric,node,endpoint)
        }
    }
}
