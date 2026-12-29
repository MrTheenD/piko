extension {
    name = "extensions/withheld-bypass/withheld-bypass.mpe"
}

android {
    namespace = "app.morphe.extension.withheldbypass"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    compileOnly(project(":extensions:withheld-bypass:stub"))
    compileOnly(libs.annotation)

    testImplementation(project(":extensions:withheld-bypass:stub"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
}
