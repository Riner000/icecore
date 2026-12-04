plugins {
    `java-library`
}

group = "icestudio.icecore"
version = "0.1.0"

// Biên dịch ra bytecode Java 21 để chạy được trên cả JDK 21 (1.21.11) lẫn JDK 25 (26.x).
tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.encoding = "UTF-8"
}

tasks.register<JavaExec>("selfTest") {
    group = "verification"
    description = "Chạy bộ kiểm thử tự viết (không cần thư viện ngoài)."
    dependsOn("classes", "testClasses")
    classpath = sourceSets["main"].output + sourceSets["test"].output
    mainClass.set("icestudio.icecore.common.SelfTest")
    jvmArgs("-Dstdout.encoding=UTF-8")
}
