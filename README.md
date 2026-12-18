# WellnessApp

Track sleep, exercise and meals, review seven-day trends and ask a local AI assistant about your wellness logs. Sleep and exercise can be recorded separately or together.

## Run on Windows

1. Download and extract the repository or clone it with Git.
2. Open **Setup.cmd**. Select C to check prerequisites, B for basic use or Enter for the full installation with Ollama.
3. For a USB-connected Android phone, run **Run-USB.cmd**. For an emulator, open the repository root in VS Code, start the **Run backend** task and run the **android** folder in Android Studio.
4. Sign in with **student1** or **student2** and the demo password generated during setup.

The APK requires the PC backend. For Wi-Fi on a new PC, generate your own certificate and rebuild the app following [the setup guide](START_HERE.txt). Keep your local environment file and private keys out of Git.

## Project layout

- [Android app](android/) uses Kotlin, XML layouts and Retrofit.
- [Backend](backend/) provides ASP.NET Core APIs, JWT authentication and MySQL persistence.
- [Setup](setup/) checks Windows dependencies and configures the database.
- [Tests](tests/) exercise records and AI reviews against a disposable database.

See [START_HERE.txt](START_HERE.txt) for detailed instructions and [requirements.txt](requirements.txt) for prerequisites.
