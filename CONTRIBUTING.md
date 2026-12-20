# Contributing

Thanks for wanting to help. Bug reports, ideas and pull requests are all welcome.

## Questions and ideas

Ask in [Discussions](https://github.com/LeonManuel0705/prismarin/discussions). Setups, screenshots of your network and feature ideas fit there too.

## Bugs

Open an [issue](https://github.com/LeonManuel0705/prismarin/issues/new/choose) with the versions of PRISMARIN, Paper and Velocity, the storage mode, what you did and what happened, and the relevant part of the server log. A list of the other plugins on that server helps a lot.

## Pull requests

1. Fork the repository and branch off `main`.
2. Build and test with Java 21 or newer:

```bash
./gradlew build     # compile and run the unit tests
./gradlew dist      # the three plugin jars in dist/
```

   `./gradlew integrationTest` runs the database tests with Testcontainers and needs Docker; CI runs it on every pull request as well.
3. Follow [docs/conventions.md](docs/conventions.md): texts in both `messages_en.yml` and `messages_de.yml`, every feature switchable, I/O off the main thread, tests for new logic.
4. Update the docs in `docs/` when behaviour, commands, permissions or config keys change.
5. Keep one topic per pull request and describe how you tested it.

By opening a pull request you confirm that you wrote the change or have the right to submit it. You license it under the license of the part you change: the [GPL 3.0](LICENSE) with the additional terms and the permission for plugins in [NOTICE](NOTICE), or the MIT License for [`api`](api/LICENSE) and [`example-paper`](example-paper/LICENSE). You also allow Leon Manuel Töpper to publish it under the MIT License or a later version of the GPL, for example when code moves into the API. You keep your copyright.
