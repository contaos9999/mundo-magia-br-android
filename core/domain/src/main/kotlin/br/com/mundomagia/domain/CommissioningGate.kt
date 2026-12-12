package br.com.mundomagia.domain

/** Single authorization to launch the platform UI; never a claim of device ownership or control. */
class CommissioningGate {
    private var expires:Long?=null
    @Synchronized fun arm(pinVerified:Boolean,explicitConsent:Boolean,now:Long):Boolean{
        expires=null
        if(!pinVerified||!explicitConsent||now<0||now>Long.MAX_VALUE-15000)return false
        expires=now+15000
        return true
    }
    @Synchronized fun consume(now:Long):Boolean{
        val end=expires?:return false
        expires=null
        return now in (end-15000)..end
    }
    @Synchronized fun revoke(){expires=null}
}
