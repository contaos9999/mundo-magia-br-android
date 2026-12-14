package br.com.mundomagia.app

import chip.devicecontroller.ChipDeviceController

/** Lab verification of the real SDK in the app process. No commissioning or demo fabric. */
internal object EmbeddedMatterSdkProbe {
    @Synchronized fun load(){
        System.loadLibrary("CHIPController")
        ChipDeviceController.loadJni()
    }
}
