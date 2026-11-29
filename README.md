# Terra 6.1 submarine

An independent Java 25 SeaRobots submarine and autonomous torpedo controller. The
project uses the SeaRobots template's Maven development and league preflight
profiles; the controllers were written against the public API without inspecting
the built-in submarine implementations.

The submarine follows sonar bearings, maintains a short-lived ranged track,
launches paired torpedoes, turns across incoming torpedo bearings, and samples
terrain ahead. Torpedoes transit toward the launch fix before acquiring contacts.
The controller is experimental: acquisition and evasive maneuvering need further
work, especially against the stronger built-in opponents.

Requires JDK 25 and Maven. `mvn test` runs the unit test; `mvn -Pcheck` runs the
league preflight. For a reproducible headless gauntlet run:

```sh
mvn -Pmatch33 -Dopponent=all -Dgames=8 -Dseed=6211
```

On the local 0.1.4 engine, a guarded 120-minute gauntlet with seed `6211`
and eight games per opponent produced the following results. These are a small
sample, not an estimate of tournament strength.

| Opponent | Wins | Losses | Draws |
| --- | ---: | ---: | ---: |
| Default | 7 | 1 | 0 |
| Gemini | 1 | 5 | 2 |
| Claude | 1 | 5 | 2 |
| Codex | 2 | 5 | 1 |

The service registration and Maven `sub.class` identify
`se.hirt.searobots.terra61.TerraSubmarine`. Competition source depends only on
the SeaRobots API and the Java standard library. The project is BSD-3-Clause;
see [LICENSE](LICENSE).
