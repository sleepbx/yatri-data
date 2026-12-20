plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}
kotlin { jvmToolchain(17) }
application { mainClass.set("app.yatri.robot.MainKt") }
dependencies {
    implementation(project(":core:pack"))
    testImplementation(libs.junit)
}
