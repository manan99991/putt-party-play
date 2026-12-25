---
name: tenzy-lessons
description: Every Tenzy release failure, its cause and the rule that stops it coming back. Checked by .github/tools/lessons-check.sh before every iOS run.
---
# Tenzy lessons (one line each: cause -> rule)

1. Group A/B were merged late and their tests failed only after the merge -> a branch takes the latest release branch into itself and passes the FULL iOS suite there (GitHub Macs) before it is merged. "Passed on its own branch" doesn't count.
2. A picture run picked another project's simulated phone by its name and erased it (24 Dec) -> phones are chosen only by ours.sh, which refuses anything holding an app not ours and the five known foreign ids.
3. The mini was overloaded by another project's 3 booted simulators; the full check timed out -> the mini is Tenzy-release only until 1.2.71 is out; every run prints its BUSY readings, and a failure under load is re-run alone before it's called a fault.
4. Tests that fail alone are real -> fix the same day, add a line here; never just re-run.
5. A background job can't open the login keychain (errSecInternalComponent), even with codesign allowed -> device signing uses a throwaway keychain made by the job, never Manan's.
6. The first phone log printed the signing identity into public ci-logs -> public logs carry only whitelisted pass/fail lines; signing/identity/profile lines are filtered out.
7. Autoruns booked 2 repeating alerts each; with medicines that went past iPhone's 64 and the diary and bedtime alerts were dropped -> nothing is booked ahead for autoruns; medicines take only the room left; diary, bedtime and monthly review are booked again at every launch.
8. Six separate autorun alerts, taps opened the runner page -> one alert per sweep, only when results exist, tap opens the result or "Ready for you".
9. Vision's horizon angle sign was assumed the wrong way: a 5 degree lean came out at 10 -> any rotation fix is tested with a picture tilted both ways and measured from the pixels.
10. An H.264 "highest quality" export just copied the file and kept the hidden cut part -> a cut is a copy only when canCopy says the cut point is safe; every job is tested for the hidden part.
11. Translations merges: textual JSON conflicts -> resolve by keeping ours and adding the other side's new keys, then json-parse the file before committing.
12. Moving versions of a shared rule (SafetyGate) re-started runs many times -> take only versions the owner calls final; test against the owner's parity file, not hand labels.
13. Conflict markers or broken JSON can slip into a merge -> lessons-check.sh fails the run on either.
