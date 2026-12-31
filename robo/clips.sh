set -euo pipefail
cd "$(dirname "$0")"
mod="$GRADLE_USER_HOME/caches/modules-2/files-2.1"
mkdir -p cp bin stubs
jars=$(find "$mod" -name '*.jar' |grep -E '/(org.robolectric|org.ow2.asm|org.conscrypt|org.bouncycastle|com.google.guava|junit|org.hamcrest|org.jetbrains.kotlin/kotlin-stdlib|javax.inject|javax.annotation|com.google.errorprone|com.google.code.findbugs|com.google.j2objc|org.checkerframework|org.jetbrains/annotations|org.jspecify|com.almworks.sqlite4java|com.google.auto.value)/'|sort -r|paste -sd:)
for aar in $(find "$mod"/androidx.test* -name '*.aar'); do
  unzip -p "$aar" classes.jar > "cp/$(basename "$aar").jar"
done
sdk="$PWD/android-all-instrumented-14-robolectric-10818077-i7.jar"
test -f "$sdk"
for aar in $(find "$mod"/androidx.media3 -name "*.aar"); do
  unzip -p "$aar" classes.jar > "cp/$(basename "$aar").jar"
done
printf '1\n00:00:00,200 --> 00:00:01,600\n中文内封字幕测试\n' > sample.srt
for name in libx264 libx265; do
  ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=640x360:rate=24:duration=2 -i sample.srt -map 0:v -map 1:s -an -c:s srt -c:v "$name" -preset ultrafast -x265-params pools=none:frame-threads=1:log-level=error -threads 2 "$name.mkv"
  ffmpeg -v error -xerror -i "$name.mkv" -f null -
done
cp="bin:$jars:cp/*:$sdk"
javac -proc:none -encoding UTF-8 -cp "$cp" -d bin MkvReadTest.java Sdk34.java
mkdir -p bin/META-INF/services
echo tv.orson.Sdk34 > bin/META-INF/services/org.robolectric.pluginapi.SdkProvider
java -Drobolectric.offline=true -Drobolectric.dependency.dir="$PWD" -cp "$cp" org.junit.runner.JUnitCore tv.orson.MkvReadTest
