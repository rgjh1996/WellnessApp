"""Use --records or --demo with a fresh disposable database."""                                  # Author ryan
import base64                                                                                    # Decode the public JWT claims.
import json                                                                                      # Encode requests and parse replies.
import os                                                                                        # Read test configuration without embedding passwords.
import sys                                                                                       # Require explicit approval for the demo.
import time                                                                                      # Compare the token expiry to the current time.
from contextlib import ExitStack, closing                                                        # Release connections and test sessions even on failure.
from datetime import date, timedelta                                                             # Date the sample entry using this PC's calendar.
from http.client import HTTPConnection                                                           # Use a direct connection without proxies or redirects.
from pathlib import Path                                                                         # Locate the project's local configuration.

PORT = int(os.getenv("WELLNESS_TEST_PORT", "5211"))                                              # Set this to the local test API's listening port.
ANALYSE = "/api/agent/analyse"                                                                   # Request a new analysis.
HISTORY = "/api/agent/recommendations"                                                           # Read suggestions saved for one person.
RECORDS = "/api/records"                                                                         # Manage the temporary wellness entry.


def demo_password():                                                                             # Use DEMO_PASSWORD or the project copy of .env.local.
    password = os.getenv("DEMO_PASSWORD")                                                        # Prefer the isolated test environment.
    config = Path(__file__).resolve().parents[1] / ".env.local"                                  # Find the file relative to this script.
    if not password and config.is_file():                                                        # Keep the password out of command-line arguments.
        for line in config.read_text(encoding="utf-8-sig").splitlines():                         # Accept Windows and Unix line endings.
            if line.startswith("DEMO_PASSWORD="):                                                # Read only the setting used by both demo accounts.
                password = line.split("=", 1)[1]                                                 # Preserve any equals signs in the password.
    if not password:                                                                             # Stop before trying to authenticate.
        raise SystemExit("Set DEMO_PASSWORD for the temporary test database.")                   # Never print the password.
    return password                                                                              # Pass it directly to the login request.


def call(method, path, token=None, data=None, expected=200):                                     # Exercise the same HTTP routes as Android.
    headers = {"Content-Type": "application/json"}                                               # The API accepts JSON requests.
    if token:                                                                                    # Anonymous calls intentionally omit this header.
        headers["Authorization"] = "Bearer " + token                                             # Attach the current login's JWT.
    body = json.dumps(data).encode() if data is not None else None                               # GET and DELETE have no body.
    with closing(HTTPConnection("127.0.0.1", PORT, timeout=180)) as api:                         # Keep all traffic local.
        api.request(method, path, body, headers)                                                 # Send one request to the running test API.
        response = api.getresponse()                                                             # Read the HTTP result before interpreting JSON.
        if response.status != expected:                                                          # Treat unexpected successes and failures alike.
            raise AssertionError(                                                                # Hide private data.
                f"{method} {path} returned {response.status}, expected {expected}"               # Show the failed status check.
            )                                                                                    # Stop on the first unexpected result.
        return json.load(response) if expected == 200 or expected == 201 else None               # Skip empty or error responses.


def logout(token):                                                                               # Called once for each login created by the test.
    call("POST", "/api/auth/logout", token, expected=204)                                        # Revoke the active session.
    call("GET", HISTORY, token, expected=401)                                                    # Even an unexpired JWT must now fail.


def login(username, password, cleanup):                                                          # Inspect each token and register its cleanup.
    credentials = {"username": username, "password": password}                                   # Use the two seeded accounts.
    token = call("POST", "/api/auth/login", data=credentials)["token"]                           # Read the Android login response.
    cleanup.callback(logout, token)                                                              # Revoke this session even if the next check fails.
    header, payload, signature = token.split(".")                                                # Require the three compact JWT segments.
    claims = json.loads(base64.urlsafe_b64decode(payload + "==="))                               # Inspect claims only. The API verifies signatures.
    metadata = json.loads(base64.urlsafe_b64decode(header + "==="))                              # Inspect the public header, not the signing key.
    assert metadata["alg"] == "HS256" and claims["iss"] == "WellnessCA"                          # Confirm the algorithm and issuer.
    assert claims["aud"] == "WellnessCA.Android" and claims["jti"]                               # Confirm audience and unique session identifier.
    assert header and signature and 0 < claims["exp"] - time.time() <= 28860                     # Allow one minute for clock drift.
    if call("GET", RECORDS, token) != [] or call("GET", HISTORY, token) != []:                   # Protect existing demo data.
        raise SystemExit("Use a fresh database with empty records and recommendations.")         # Stop before any test writes.
    return token                                                                                 # Use the bearer token only for this run.


def analyse(token, goal, consent, expected_tool, should_save):                                   # Check decisions without matching the model's prose.
    data = dict(goal=goal, sleepTarget=8, exerciseTarget=30, allowSave=consent)                  # Compare both goals to one entry.
    result = call("POST", ANALYSE, token, data)                                                  # Let the agent choose which tool to use.
    trace = " ".join(result["steps"])                                                            # Ignore optional tool ordering.
    assert expected_tool in trace and result["summary"].strip()                                  # Require a relevant observation and feedback.
    assert result["saved"] is should_save                                                        # Check the reported outcome.
    if goal == "balance":                                                                        # Both daily averages are needed for this goal.
        assert "GetSleepHistory" in trace and "GetExerciseHistory" in trace                      # Allow the agent to choose either order.
    if should_save:                                                                              # A saved result must show evidence of an action.
        assert "SaveRecommendation" in trace                                                     # The agent invoked the permitted write tool.
    return result["summary"]                                                                     # Compare this with the persisted suggestion.


def check_records(first, second):                                                                # Log sleep in the morning and exercise later.
    today = date.today().isoformat()                                                             # The API and test use the same local date.
    sleep = dict(date=today, sleepHours=7.5, notes="  Morning  ")                                # No activity or minutes.
    walk = dict(date=today, activity="  Walk  ", exerciseMinutes=20)                             # No sleep field.
    combined = dict(walk, sleepHours=7.5)                                                        # Old clients still submit both measurements.

    for invalid in (                                                                             # Reject incomplete entries before storing anything.
        {}, {"notes": "Only notes"}, {"activity": "Run"},                                        # No measurement, or missing duration.
        {"exerciseMinutes": 5}, {"activity": " ", "exerciseMinutes": 5},                         # No name for active minutes.
        {"sleepHours": 8, "activity": "Run"},                                                    # A sleep value cannot hide half an exercise.
        {"sleepHours": -0.1}, {"sleepHours": 24.1},                                              # Test fractional values just outside the range.
        {"activity": "Run", "exerciseMinutes": -1},                                              # Negative duration.
        {"activity": "Run", "exerciseMinutes": 1441},                                            # More than one day.
        {"sleepHours": 7, "date": (date.today() + timedelta(days=1)).isoformat()},               # Future day.
    ):                                                                                           # Each case should fail independently.
        call("POST", RECORDS, first, dict({"date": today}, **invalid), expected=400)             # No write.
    assert call("GET", RECORDS, first) == []                                                     # The list is still empty.

    with ExitStack() as remove:                                                                  # Only delete rows created by this test.
        night = call("POST", RECORDS, first, sleep, 201)                                         # Create a sleep-only entry.
        path = f"{RECORDS}/{night['id']}"                                                        # Use the generated ID for a specific row.
        remove.callback(call, "DELETE", path, first, expected=204)                               # Soft delete at the end.
        assert night["sleepHours"] == 7.5 and night["notes"] == "Morning"                        # Keep fractions and trim notes.
        assert night["activity"] is None and night["exerciseMinutes"] is None                    # No invented rest day.
        later = call("POST", RECORDS, first, walk, 201)                                          # Add exercise independently.
        other = f"{RECORDS}/{later['id']}"                                                       # The same date can have multiple records.
        remove.callback(call, "DELETE", other, first, expected=204)                              # Clean up the second record too.
        assert later["sleepHours"] is None and later["activity"] == "Walk"                       # Trim the label.
        assert call("GET", RECORDS, first) == [later, night]                                     # Newest ID first for a shared date.
        assert call("GET", RECORDS, second) == []                                                # No records leak into another profile.
        call("GET", path, second, expected=404)                                                  # A guessed ID is invisible.
        call("PUT", path, second, walk, 404)                                                     # Another account cannot overwrite it.
        call("DELETE", path, second, expected=404)                                               # Another account cannot hide it.
        call("PUT", path, first, {"date": today}, 400)                                           # An edit cannot remove every measurement.
        assert call("GET", path, first) == night                                                 # Failed requests leave saved values unchanged.

        updated = call("PUT", path, first, combined)                                             # Add exercise to the original entry.
        assert updated["sleepHours"] == 7.5 and updated["exerciseMinutes"] == 20                 # Both preserved.
        updated = call("PUT", path, first, dict(walk, sleepHours=None))                          # Explicitly clear sleep.
        assert updated["sleepHours"] is None and updated["exerciseMinutes"] == 20                # No phantom zero.
        rest = call("PUT", path, first, dict(date=today, exerciseMinutes=0))                     # Explicit rest.
        assert rest["activity"] == "Rest" and rest["exerciseMinutes"] == 0                       # Zero is measurable.
        zero = call("PUT", path, first, dict(date=today, sleepHours=0))                          # Logged zero hours of sleep.
        assert zero["sleepHours"] == 0 and zero["exerciseMinutes"] is None                       # Clear old exercise.
        assert zero["activity"] is None and call("GET", other, first) == later                   # Sibling unchanged.
    assert call("GET", RECORDS, first) == []                                                     # Both deleted rows disappear.
    call("GET", path, first, expected=404)                                                       # Deleted data also stays out of the detail view.
    print("PASS  Separate and combined logs, edits, zeros, validation, deletion and isolation")  # CRUD.


def run():                                                                                       # Leave a saved suggestion only in the full demo.
    password = demo_password()                                                                   # Use the same password as the newly seeded API.
    call("GET", HISTORY, expected=401)                                                           # A missing token must fail.
    wrong = {"username": "student1", "password": "wrong"}                                        # A seeded password has at least eight characters.
    call("POST", "/api/auth/login", data=wrong, expected=401)                                    # Reject an incorrect password.
    with ExitStack() as cleanup:                                                                 # Run cleanup callbacks in reverse order.
        first = login("student1", password, cleanup)                                             # Owns the sample entry.
        second = login("student2", password, cleanup)                                            # Must never see the first account's data.
        invalid = dict(goal="unknown", sleepTarget=8, exerciseTarget=30, allowSave=True)         # Unsupported goal.
        call("POST", ANALYSE, first, invalid, expected=400)                                      # Reject invalid requests before model calls.
        print("PASS  Login, JWT format and expiry, missing credentials and goal validation")     # Exclude all token data.

        check_records(first, second)                                                             # Check both profiles without needing Ollama.
        if sys.argv[1:] == ["--records"]:                                                        # Suitable for basic setup or an offline computer.
            return                                                                               # ExitStack still signs both users out.

        empty = analyse(second, "balance", True, "GetSleepHistory", False)                       # Empty data cannot create advice.
        assert "no records" in empty and call("GET", HISTORY, second) == []                      # Check what was shown and what was stored.
        today = date.today()                                                                     # Use distinct dates so fabricated zeros would change the averages.
        sleep = dict(date=today.isoformat(), sleepHours=8)                                       # Sleep target met, exercise unknown.
        item = call("POST", RECORDS, first, sleep, 201)                                          # Only sleep is present.
        path = f"{RECORDS}/{item['id']}"                                                         # Edit this specific row later.
        cleanup.callback(call, "DELETE", path, first, expected=204)                              # Remove the test reading.
        partial = analyse(first, "balance", True, "GetSleepHistory", False)                      # No measured gap.
        assert "Exercise: no records" in partial and "missing measurement" in partial            # No false success.

        call("PUT", path, first, dict(sleep, sleepHours=6))                                      # Now below the sleep target.
        yesterday = (today - timedelta(days=1)).isoformat()                                      # Exercise on a different date.
        for minutes in (20, 25):                                                                 # Two walks must count as one day with 45 minutes.
            walk = dict(date=yesterday, activity="Walk", exerciseMinutes=minutes)                # No sleep value.
            row = call("POST", RECORDS, first, walk, 201)                                        # Save each walk separately.
            cleanup.callback(call, "DELETE", f"{RECORDS}/{row['id']}", first, expected=204)      # Remove it.
        result = analyse(first, "balance", False, "GetExerciseHistory", False)                   # Read both averages.
        assert "Sleep: 6 h/day over 1 logged day" in result                                      # Yesterday adds no zero hours.
        assert "Exercise: 45 min/day over 1 logged day" in result                                # Today adds no zero minutes.
        analyse(first, "sleep", False, "GetSleepHistory", False)                                 # A shortfall without consent is preview only.
        assert call("GET", HISTORY, first) == []                                                 # Confirm that the database stayed unchanged.
        analyse(first, "exercise", True, "GetExerciseHistory", False)                            # Meeting the goal requires no action.
        assert call("GET", HISTORY, first) == []                                                 # Permission alone must not trigger a save.
        print("PASS  Empty, partial and separate histories, combined totals and consent")        # Two decisions left history empty.

        summary = analyse(first, "sleep", True, "GetSleepHistory", True)                         # Authorise one personalised suggestion.
        saved = call("GET", HISTORY, first)                                                      # Read the new recommendation from MySQL through the API.
        assert len(saved) == 1 and saved[0]["summary"] == summary                                # Check that exactly one result was persisted.
        assert call("GET", HISTORY, second) == []                                                # Confirm the recommendation belongs only to student1.
        print("PASS  Sleep shortfall, consent, saved recommendation and account isolation")      # Report the action.
    print("PASS  Test rows removed and both JWTs revoked. One demo suggestion remains.")         # Use a fresh DB next time.


if __name__ == "__main__":                                                                       # Importing this file never sends requests.
    if sys.argv[1:] not in (["--records"], ["--demo"]) or not __debug__:                         # Require explicit consent and active Python assertions.
        raise SystemExit(                                                                        # Print safe usage.
            "Use a disposable database. Run tests/check_features.py --records or --demo."        # Require explicit opt-in.
        )                                                                                        # Stop before opening any connection.
    run()                                                                                        # Execute the live checks using the standard library.
