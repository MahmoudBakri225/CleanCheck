# CleanCheck: run each test area separately

Each runner is isolated so a failure in one type does not hide the result of another.

- Unit and non-GUI functional cases: `powershell -ExecutionPolicy Bypass -File scripts/test-suites/Test-CleanCheck-Unit.ps1`
- JavaFX GUI automation (navigation, analysis, Class Mode, rules, exports): `powershell -ExecutionPolicy Bypass -File scripts/test-suites/Test-CleanCheck-GuiAutomation.ps1`
- SQLite persistence: `powershell -ExecutionPolicy Bypass -File scripts/test-suites/Test-CleanCheck-Database.ps1`
- API integration tests (server uses a temporary port/database): `powershell -ExecutionPolicy Bypass -File scripts/test-suites/Test-CleanCheck-Api.ps1`
- Presentation structure/content: `powershell -ExecutionPolicy Bypass -File scripts/test-suites/Test-CleanCheck-Presentation.ps1`
- Postman: start the local server on a free port (default collection port is 8181), import `postman/CleanCheck_Local_API.postman_collection.json`, then run it. Or run `Test-CleanCheck-Postman.ps1` if Newman is installed.

The project already keeps JUnit test cases in separate classes under `src/test/java`; the runners select those classes without combining their test methods. The Postman collection contains JavaScript request tests because Postman does not execute Java/JUnit classes.

For Postman, start a server against a project folder with a command similar to:

`.\mvnw.cmd "-Dexec.mainClass=com.cleancheck.application.WebServer" "-Dexec.args=C:\path\to\sample-project 8181" exec:java`

The POST scan request creates local history rows. Use a disposable project and a test database profile when you do not want those rows in your normal history.

Run the presentation check with the provided deck path: powershell -ExecutionPolicy Bypass -File scripts/test-suites/Test-CleanCheck-Presentation.ps1 -PresentationPath D:\Project\CleanCheck_Presentation.pptx.
- Verified Fix automation (isolated because it changes a temporary source file and exercises rollback): `powershell -ExecutionPolicy Bypass -File scripts/test-suites/Test-CleanCheck-VerifiedFix.ps1`
