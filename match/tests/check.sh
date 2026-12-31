set -euo pipefail
cd "$(dirname "$0")/.."
t=$(mktemp -d)
python3 generate.py "$t"
javac -encoding UTF-8 --release 8 -d "$t" "$t"/TitleIndex.java tests/*.java tests/legacy/*.java stubs/org/orson/tvplayer/data/metadata/{ParsedMediaFilename,TmdbApiClient,TmdbTitle}.java stubs/org/orson/tvplayer/data/local/MediaItemEntity.java src/tv/orson/{EpisodeLabel,LocalEvidence,SiblingHints,Initials,FolderTitle,MatchQueue,FilmResolver,FilmNames,FolderLookup,SeriesLookup}.java
java -cp "$t" MovieTest
java -cp "$t" tv.orson.MatchTest
java -cp "$t" tv.orson.RecognitionTest
java -cp "$t" tv.orson.FolderTest
java -Xmx64m -cp "$t" tv.orson.MatchQueueStress
java -cp "$t" tv.orson.Recognition60Test
