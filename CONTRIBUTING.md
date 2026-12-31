# Contributing

Bug reports and ideas are welcome as [issues](../../issues).

**Before you change code**, open an issue and say what you have in mind. That saves you work on something that does not fit or is already being made.

**Then:**

1. Set up the project as described in [docs/building.md](docs/building.md).
2. Keep one change per pull request, with a test where that is possible.
3. Format the code with ktfmt and run the tests. GitHub runs them again for every pull request.

Shared code has to work on every system, not only on Android: put it in `shared`, and only what a system really does differently in its own folder.

Do not copy code, texts or pictures from other apps unless their license allows it, and then say where they are from.
