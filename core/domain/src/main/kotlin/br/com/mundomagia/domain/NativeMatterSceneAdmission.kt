package br.com.mundomagia.domain

/** Only the exact native fabric/node/endpoint and direction in an already
 * consumed residential grant may be submitted. No I/O or JNI under this class.
 * The patched SDK acquires this monitor AFTER its stack lock and holds it
 * through native submission. This is the existing authority, not a new grant.
 */
class NativeMatterSceneAdmission(
    private val authority:ProtectedSessionAuthority,
    private val grant:ProtectedSessionAuthority.Grant,
    private val context:SecurityContext?,
    scene:ResidentialScene,
    private val wall:()->Long,
) {
    enum class Operation { CONNECT, DESCRIPTOR, STATE, ON, OFF }
    private val scene=scene.copy(steps=scene.steps.toList())
    private val bound=residentialExecutionTarget(this.scene,false,"")
    val monitor:Any get()=authority

    private fun step(target:NativeMatterSceneTarget):ResidentialStep? =
        scene.steps.singleOrNull{it.resource=="${target.node}/${target.endpoint}"}
            .takeIf{scene.provider==SceneProvider.NATIVE_MATTER&&scene.base==target.fabric}

    private fun authorized(target:NativeMatterSceneTarget):Boolean =
        scene.valid()&&(!scene.identified()||scene.ownedBy(context?.profileId))&&step(target)!=null&&scene.window.permits(wall())&&
            (!PersonalResidentialAssociation.isReference(scene.spellId)||(grant.physicalOrigin!=null&&grant.personalSpell?.let(PersonalResidentialAssociation::reference)==scene.spellId))&&
            grant.started&&authority.decisionForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,bound,context)==PolicyDecision.ALLOW

    fun allowed(target:NativeMatterSceneTarget):Boolean=synchronized(authority){authorized(target)}

    /** The guard MUST already own the actual authority monitor. A write is
     * consumed at admission even if native submission or readback fails. */
    fun admit(target:NativeMatterSceneTarget,operation:Operation):Boolean {
        if(!Thread.holdsLock(authority)||!authorized(target))return false
        val step=step(target)?:return false
        return when(operation){
            Operation.CONNECT,Operation.DESCRIPTOR,Operation.STATE->true
            Operation.ON,Operation.OFF->step.on==(operation==Operation.ON)&&grant.nativeSceneWrites.add(step.resource)
        }
    }
}
