package br.com.mundomagia.domain

/** Scope of a complete direct CRL under the exact approved issuer.
 * A PAA may be vendor-neutral; the registry VID may then identify the CA operator.
 * This does not grant a PAI or DAC permission to use another vendor's identity.
 */
object MatterCrlPointIdentity {
    fun matches(isPaa:Boolean,issuerVid:Int?,issuerPid:Int?,pointVid:Int,pointPid:Int,deviceVid:Int,devicePid:Int):Boolean {
        if(deviceVid !in 1..0xFFEF||devicePid !in 1..65535||pointVid !in 0..65535||pointPid !in 0..65535)return false
        return if(isPaa){
            issuerPid==null&&pointPid==0&&(issuerVid==null||issuerVid==deviceVid&&pointVid==issuerVid)
        }else{
            issuerVid==deviceVid&&pointVid==deviceVid&&
                (issuerPid==null&&pointPid==0||issuerPid==devicePid&&pointPid==issuerPid)
        }
    }
}
