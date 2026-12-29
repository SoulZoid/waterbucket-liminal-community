# Waterbucket Liminal

Liminal is a cooperative horror expedition mod for Minecraft Java Edition
1.21.5 and Fabric. Form a party, explore seeded architectural spaces and find
a route to the next floor. The server tracks membership, floor state and
deaths. Darkness changes the atmosphere and can cause damage under the
configured world policy. Invite a teammate from the arrival room with
`/liminal invite <player>`. They can accept with `/liminal join <leader>`
before descending.

![Seed 719 arrival room seen from the player’s viewpoint](docs/images/arrival-seed-719.png)

The client GameTests captured the arrival room and [its tiled tunnel](docs/images/tunnel-seed-719.png).

## Architecture

The generation code builds seeded layouts, places architecture and furnishings,
and shares floor state with the client. Native client rendering adds textured
room meshes, fixture lighting, flashlight illumination and water surfaces.
Environmental sound combines a changing room-tone bed with positional cues.
The physical interface includes collision-aware doors and furniture, drawers,
equipment handling and shared expedition fixtures. Server state coordinates
party invitations, joining, leadership changes and what happens when players
leave.

The standalone edition starts procedural expeditions using the bundled
catalog. Office scenarios that require a separately supplied Meridian catalog
are outside the standalone build.

The mod separates common code in `src/main` from client presentation in
`src/client`. JUnit tests live in `src/test` and Fabric GameTests in
`src/gametest`.

## Using the source as a reference

- **Seeded layouts and recovery.** Start in
  [generation](src/main/java/dev/waterbucket/liminal/generation) and
  [expedition](src/main/java/dev/waterbucket/liminal/expedition) for room
  layouts, shared party state and the transition between floor footprints.
- **Rendering and sound.** The separate
  [client source set](src/client/java/dev/waterbucket/liminal/client) shows how
  nearby room geometry, flashlight lighting, water, and positional sound can
  follow the same expedition without putting client classes on the server.
- **Physical interactions.** The
  [foundation package](src/main/java/dev/waterbucket/liminal/foundation)
  illustrates collision shapes and server-managed interactive fixtures.
  GameTests cover structural and interaction behavior in disposable worlds.
- **Verification.** The [GameTests](src/gametest) cover both launch
  environments. The two-client harness in
  [tools/equipment](tools/equipment) exercises real connections, party
  creation, leadership changes and clean shutdown on loopback.

## Build and run

Install a Java 21 JDK. From the project root:

```sh
./gradlew build
./gradlew runClient
```

`build` runs JUnit, the server GameTests and the model/source visual audit.
The remapped mod JAR is in `build/libs`. Dependencies resolve from public
repositories. To install the mod in Minecraft 1.21.5, use Fabric Loader
0.16.14, Fabric API 0.128.2+1.21.5 and GeckoLib 5.1.0 alongside the Liminal JAR.

For a local dedicated instance, copy `dev/server.properties.example` to
`run/server/server.properties`. Once you have accepted the Minecraft EULA
for that instance, run `./gradlew runServer`. The example uses loopback,
online authentication and an enforced whitelist. Use a new world for
development and testing.

## Tests and asset generation

- Run `./gradlew test -x runGameTest` for JUnit, or add
  `-PexpeditionSweep` to exercise the extended seed sweep.
- Run `./gradlew runGameTest` for dedicated GameTests.
- Run `./gradlew runClientGameTest` with a display or under Xvfb. The
  procedural, benchmark and visual tours accept `-PliminalProceduralTour`,
  `-PliminalBenchmarkTour` and `-PliminalVisualTour`, respectively. The
  `-PliminalFoundationTour` option verifies the workbench mesh, atlas sprite
  and flashlight response in the development fixture world.
- Run `python3 tools/release_audio.py` to regenerate the air handler,
  departure and exposure cues, and freight motor, start and stop sounds.
  The generator uses FFmpeg with libvorbis and original waveforms.
- Run `python3 tools/release_visuals.py` to regenerate the public workbench
  mesh and its texture, and the standalone paint and log texture substitutions.

See [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md).
