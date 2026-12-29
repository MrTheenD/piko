group = "mrtheend"
version = "1.0.2"

val smaliRevision = libs.versions.smali.get()
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "com.github.MorpheApp.smali") useVersion(smaliRevision)
    }
}

patches {
    about {
        name = "NewX Withheld Bypass"
        description = "Standalone Morphe patch to bypass country-withheld restrictions in NewX"
        source = "https://github.com/MrTheenD/piko/tree/standalone/newx-bypass-withheld"
        author = "MrTheenD"
        contact = "na"
        website = "https://github.com/MrTheenD/piko"
        license = "GNU General Public License v3.0"
    }
}

dependencies {
    implementation(libs.morphe.patches.library)
}
