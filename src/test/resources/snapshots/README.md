# Timeline output snapshots

These files record the SVG and HTML produced for each timeline project.
Any recorded `diagnostics.txt` file contains errors that the generator currently reports
but otherwise swallows. They describe existing behavior; they are not evidence that the
recorded errors are acceptable.

The tests use a fixed clock, UTC, and the US locale. They generate files in a temporary
directory and do not modify `src/main/resources`.

Run the tests from the repository root:

```sh
mvn test
```

To regenerate snapshots after an intentional output change, explicitly run:

```sh
mvn test -Dtest=TimelineSnapshotTest -Dtimeline.snapshots.update=true
```

Review the resulting changes before committing them, then run `mvn test` to verify.
Snapshots are never created or updated automatically. Missing snapshots fail the test.
Each run also writes the newly generated files and generation logs to
`target/timeline-snapshots/`.
