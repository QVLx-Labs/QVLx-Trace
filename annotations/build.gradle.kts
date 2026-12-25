plugins {
    id("java-library")
    id("maven-publish")
}

group = "com.qvlx"
version = providers.gradleProperty("pluginVersion").get()

repositories {
    mavenCentral()
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
    withSourcesJar()
    withJavadocJar()
}

dependencies {
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

tasks.withType<JavaCompile> {
    options.release.set(21)
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            artifactId = "requirements-traceability-annotations"
            from(components["java"])
            pom {
                name = "Requirements Traceability Annotations"
                description = "Framework-neutral source annotations for IntelliJ requirements traceability."
                organization {
                    name = "QVLX LLC"
                }
                licenses {
                    license {
                        name = "Apache License, Version 2.0"
                        url = "https://www.apache.org/licenses/LICENSE-2.0"
                    }
                }
            }
        }
    }
}
