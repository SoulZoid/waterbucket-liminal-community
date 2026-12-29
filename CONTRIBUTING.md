# Contributing to Liminal

Use a Java 21 JDK and the checked-in Gradle wrapper. See the README for the
Minecraft and Fabric versions, local server setup and visual tour commands.

- Run `./gradlew build` before opening a pull request. The build includes JUnit
  and the dedicated server GameTests.
- Run `xvfb-run -a ./gradlew runClientGameTest` on a headless Linux machine
  for changes to client rendering, controls, audio or client/server handoff.
- For generation changes, include a repeatable seed, depth and expected layout.
  If a change affects persistent expedition state, exercise a fresh world and
  reopening an existing test world.
- For assets, record the author, source, license, required credit and generator
  inputs or editing history. Check that model and collision changes agree.
- Use disposable worlds and attach redacted logs or screenshots. Keep player
  identifiers, server addresses, credentials and real world saves out of issues.
