# Placed storage recovery test

Use an isolated Paper 26.3 server with Java 25, an empty flat world named `ie-test`, SQLite, loopback IP 127.0.0.1 and no players. The probe writes intentionally corrupt records, pauses storage tickers and shuts down the server. Never install it on a player server.

Use the same Slimefun Legacy and Networks 1.0.72 jars throughout. Install IE2 2.0.25 first. Stage its Kotlin runtime dependencies as in the native release suite. From this directory, set SERVER to the absolute test server directory and build the probe.

```bash
mkdir -p classes
javac -proc:none --release 25 -cp "$(find "$SERVER/libraries" "$SERVER/versions" "$SERVER/plugins" -name '*.jar' | paste -sd:)" -d classes StorageProbe.java
jar cf "$SERVER/plugins/StorageProbe.jar" -C classes . plugin.yml
```

Start a separate JVM for each phase with `java -Dprobe.phase=PHASE -jar server.jar --nogui` from the server directory. Require the corresponding `IE PASS PHASE` line and complete shutdown each time. A normal exit alone does not indicate success.

1. Run `init` then `seed` on the previous jar. This separates menu construction from the injection of nine malformed states. Copy the stopped server to a separate seed directory, including the world and all SQLite files.
2. Replace only IE2 with the candidate. Run `verify` then `repeat`. The second run injects a stale in-memory balance and repeats initialization. Both runs exercise the real Networks hold check and the synchronized storage ticker on held units.
3. Run `python3 compare.py "$SEED" "$SERVER"` from this directory before moving any items. The complete saved rows, including template markers and buffer bytes, must match.
4. Run `move` then `after`. Check six tiers of filled shells, placement vetoes, reserve plus buffer counts, and the persisted debit on restart. Placement uses a player interface proxy, not a connected client.

The checks cover restart admission and completed transfers. A crash between independent gameplay writes, server load and other plugins' direct inventory edits require separate evidence.
