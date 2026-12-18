# Running the retry-strategy experiment

This directory and `orchestrator/` produce run records and the tables computed from them.
No results are included: they come only from real runs.

## Prerequisites
- JDK 21, Python 3.10+, `tar`, and a Temporal server on `localhost:7233`
  (for local use: `temporal server start-dev`).
- Self-hosted GitHub Actions runners labelled `fgd`, with the Python, Node and Go toolchains
  your projects need. Use disposable runners: they execute third-party code.
- This repository pushed to GitHub with `.github/workflows/fgd-experiment.yml` on the default branch.
- A token allowed to dispatch that workflow and read its runs (fine-grained: Actions read and write).

## Steps
```bash
cp experiment/projects.example.json experiment/projects.json   # list your projects, pinned by SHA
./gradlew :fgd-verification-v2:jar :orchestrator:installDist
export GITHUB_TOKEN=...  HARNESS_REPO=owner/name  HARNESS_REF=main
export FGD_JAR="$(ls "$PWD"/fgd-verification-v2/build/libs/*.jar)"

# 1. Calibration (separate seed, no faults): learn which tests are flaky.
python3 experiment/plan.py experiment/projects.json --seed 1 --fraction 0 --repetitions 3 > calibration-plan.jsonl
orchestrator/build/install/orchestrator/bin/orchestrator \
  experiment/projects.json calibration-plan.jsonl calibration-records.jsonl
python3 experiment/analyze.py calibration-records.jsonl --flaky-out known_flaky.json > /dev/null

# 2. Study.
python3 experiment/plan.py experiment/projects.json --seed 20260101 > plan.jsonl
orchestrator/build/install/orchestrator/bin/orchestrator \
  experiment/projects.json plan.jsonl records.jsonl known_flaky.json
python3 experiment/analyze.py records.jsonl > tables.json
```

Commit `projects.json`, the plans, records, `known_flaky.json` and tables with your release
(`git add -f` for files listed in `.gitignore`).

## Behaviour to state in the write-up
- Test failures are retried only by the naive strategy. The policy strategy therefore cannot
  discover flakiness during the study; it quarantines tests identified in calibration.
- Failure classes come from the log signatures in `FailureClassifier.java`.
- Runs are executed one at a time. Time-to-verified-signal includes queueing and polling (15 s steps);
  for runs that end in CI failure it is the time to the final CI result.
- Compute overhead uses job duration on the runner, per logical run.
- Faults are applied to the collected evidence, not inside the project's own build steps.
- Runners are not drained and caches are not reset automatically between runs.

## Tests
```bash
./gradlew test
python3 -m unittest discover experiment/tests
```
