# Current verification results

Date: 2026-11-29

- Unit and non-GUI functional JUnit classes: 88 passed.
- JavaFX GUI automation, excluding the separately isolated Verified Fix class: 38 passed.
- SQLite database persistence: 7 passed.
- API integration tests: 10 passed.
- Verified Fix GUI automation: 4 executed; 1 failure and 3 errors. The apply workflow timed out before the fixture source changed; subsequent cases timed out interacting with the JavaFX confirmation dialog.
- Presentation file check: 37 slides and required project text verified.
- Postman collection: JSON validated; not run in Newman because Newman is not installed in this environment. The related API behavior is covered by the 10 passing JUnit API tests.

Total JUnit cases selected by the independent runners: 147. Result: 143 passed, 4 failed/errored. Do not report the full suite as green until the Verified Fix GUI automation is repaired and rerun.
