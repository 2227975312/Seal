"""Compile and run the download core in a temporary JVM-only classpath after a Debug build."""
import os
from pathlib import Path
import subprocess
import tempfile
import tomllib

ROOT = Path(__file__).resolve().parents[1]
CACHE = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
VERSIONS = tomllib.loads((ROOT / "gradle/libs.versions.toml").read_text("utf-8"))["versions"]
KOTLIN = VERSIONS["kotlin"]
CORE = (
    "download/MediaResponse", "download/DownloadEngine", "download/DownloaderV2", "download/DownloadFailure",
    "download/DownloadRetry", "download/QueueNotifications", "download/QueueScheduler",
    "download/QueueSnapshots", "download/Task", "download/media/VideoInfo",
    "download/format/FormatSelector", "download/format/ContainerPlan",
    "util/DownloadPreferences", "util/DownloadValues", "util/EngineGate",
)
TESTS = (
    "DownloadEngineTest", "ContainerPlanTest", "DownloadPolicyTest", "DownloaderInjectionTest",
    "QueueComponentsTest", "QueueLifecycleTest",
)


def jar(group, artifact, version):
    folder = CACHE / group / artifact / version
    matches = list(folder.glob(f"*/{artifact}-{version}.jar"))
    if len(matches) != 1:
        raise SystemExit(f"请先运行 Debug 构建并检查 Gradle 缓存：{folder}")
    return str(matches[0])


def main():
    stdlib = jar("org.jetbrains.kotlin", "kotlin-stdlib", KOTLIN)
    plugin = jar("org.jetbrains.kotlin", "kotlin-serialization-compiler-plugin-embeddable", KOTLIN)
    compiler = [
        stdlib,
        jar("org.jetbrains.kotlin", "kotlin-compiler-embeddable", KOTLIN),
        jar("org.jetbrains.kotlin", "kotlin-build-tools-api", KOTLIN),
        jar("org.jetbrains.kotlin", "kotlin-daemon-embeddable", KOTLIN),
        jar("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10"),
        jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.8.0"),
        jar("org.jetbrains", "annotations", "13.0"),
    ]
    runtime = [
        stdlib,
        jar("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", VERSIONS["coroutines"]),
        jar("org.jetbrains.kotlinx", "kotlinx-serialization-core-jvm", VERSIONS["serialization"]),
        jar("org.jetbrains.kotlinx", "kotlinx-serialization-json-jvm", VERSIONS["serialization"]),
        jar("junit", "junit", VERSIONS["junit4"]),
        jar("org.hamcrest", "hamcrest-core", "1.3"),
    ]
    sources = [
        str(ROOT / f"app/src/{scope}/java/com/junkfood/seal/{name}.kt")
        for scope, names in (("main", CORE), ("test", TESTS))
        for name in names
    ]
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run([
            "java", "-cp", os.pathsep.join(compiler), "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
            "-no-stdlib", "-no-reflect", f"-Xplugin={plugin}", "-classpath", os.pathsep.join(runtime),
            "-d", classes, *sources,
        ], check=True)
        subprocess.run([
            "java", "-cp", os.pathsep.join([classes, *runtime]), "org.junit.runner.JUnitCore",
            *(f"com.junkfood.seal.{test}" for test in TESTS),
        ], check=True)


if __name__ == "__main__":
    main()
