plugins {
    id("java")
}

group = "com.qvlx"
version = providers.gradleProperty("pluginVersion").get()

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    implementation(project(":annotations"))
}

tasks.withType<JavaCompile> {
    options.release.set(21)
}
