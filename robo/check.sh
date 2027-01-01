set -euo pipefail
if [ "$#" = 2 ]; then
  apk=$(realpath "$1")
  libs="$(realpath "$2")/lib/*"
fi
cd "$(dirname "$0")"
mod="$GRADLE_USER_HOME/caches/modules-2/files-2.1"
mkdir -p cp bin stubs
jars=$(find "$mod" -name '*.jar' |grep -E '/(org.robolectric|org.ow2.asm|org.conscrypt|org.bouncycastle|com.google.guava|junit|org.hamcrest|org.jetbrains.kotlin/kotlin-stdlib|javax.inject|javax.annotation|com.google.errorprone|com.google.code.findbugs|com.google.j2objc|org.checkerframework|org.jetbrains/annotations|org.jspecify|com.almworks.sqlite4java|com.google.auto.value)/'|sort -r|paste -sd:)
for aar in $(find "$mod"/androidx.test* -name '*.aar'); do
  unzip -p "$aar" classes.jar > "cp/$(basename "$aar").jar"
done
sdk="$PWD/android-all-instrumented-14-robolectric-10818077-i7.jar"
test -f "$sdk"
cp -r ../match/stubs/* stubs/
sed -i 's/throw new AssertionError();/return Boolean.TRUE;/' stubs/kotlinx/coroutines/JobKt.java
sed -i 's/public LibraryAction/public kotlin.jvm.functions.Function0 run; public LibraryAction/;s/callback){}/callback){run=callback;}/' stubs/org/orson/tvplayer/ui/screens/LibraryAction.java
python3 ../match/generate.py .
javac --release 8 -cp "$ANDROID_HOME/platforms/android-35/android.jar" -d bin $(find stubs -name '*.java'|grep -vE 'tv/repair/(TitleHints|MovieLookup).java') ../match/tests/legacy/{TitleHints,MovieLookup}.java ../match/src/tv/orson/*.java TitleIndex.java
cp="bin:$jars:cp/*:$sdk"
javac -proc:none -encoding UTF-8 -cp "$cp" -d bin MatchUiTest.java SearchTest.java Sdk34.java
mkdir -p bin/META-INF/services
echo tv.orson.Sdk34 > bin/META-INF/services/org.robolectric.pluginapi.SdkProvider
menu=false
if [ "$#" = 2 ]; then
  # Exercise the actual action, menu listener and helper DEX against the same simulated repositories.
  temp=$(mktemp -d)
  javac -proc:none -cp "$libs" -d "$temp" Extract.java
  (cd "$temp" && unzip -q "$apk" classes.dex classes4.dex && java -cp ".:$libs" Extract)
  for module in runtime ui animation-core; do
    aar=$(find "$mod" -path "*/$module-android/1.7.8/*/*.aar" -print -quit)
    unzip -p "$aar" classes.jar > "$temp/$module.jar"
  done
  cp="$temp/*:$cp:$(find "$mod" -name "kotlinx-serialization-*-jvm-1.7.3.jar"|paste -sd:)"
  menu=true
fi
java -Dorson.menu.dex="$menu" -Drobolectric.offline=true -Drobolectric.dependency.dir="$PWD" -cp "$cp" org.junit.runner.JUnitCore tv.orson.MatchUiTest tv.orson.SearchTest
