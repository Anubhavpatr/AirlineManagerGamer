# Run log: merge, push, deploy to Railway, demo, teardown

Re-runs continue at the first step that is not DONE.

| Step | State |
|---|---|
| 1 Preflight | **STOPPED: main folder has changes** (2026-12-15 23:46) |
| 2 Merge and push | not started |
| 3 CI and images | not started |
| 4 Deploy to Railway | not started |
| 5 Smoke test | not started |
| 6 15 minutes | not started |
| 7 Teardown | not needed yet, nothing was created |
| 8 Report | preflight stop reported |

## Step 1, 2026-12-15 23:45

| Check | Result |
|---|---|
| `gh auth status` | signed in, scopes `gist`, `read:org`, `repo`, `workflow` |
| `railway whoami` | signed in, CLI 5.88.0 |
| This worktree | clean, HEAD d8dbe31 |
| Main folder | on `main`, 16543fa, equal to `origin/main`, **but two untracked files** |
| `scripts/railway/*.ps1` | 4 files, 0 parse errors |
| `./gradlew build -x integrationTest --continue` | not run again: it passed on 2026-12-15 and only a Markdown file was committed after it |
| Merge preview (`git merge-tree`) | no conflicts |
| Railway plan | not shown by the CLI. Usage this period $0.005, limits $5 soft and $10 hard |
| Railway project `airline-manager-demo` | does not exist |

The untracked files in `C:\Projects\JavaSpringLearning`, both created 2026-12-15 19:36, in no commit of any branch:

- `qodana.yaml`
- `.github/workflows/qodana_code_quality.yml`

The brief says to stop when the main folder is not clean. They were not moved, committed or deleted, because this agent
did not create them. Committing them has an effect: the workflow runs Qodana on every push to `main` and pull request,
has write permission on the repository contents and needs the secret `QODANA_TOKEN`.

### Continue

In `C:\Projects\JavaSpringLearning`, either commit the two files, or leave them out of git without deleting them:

```powershell
Add-Content .git\info\exclude "qodana.yaml"
Add-Content .git\info\exclude ".github/workflows/qodana_code_quality.yml"
git status
```

Then run the prompt again.

## Findings for the next steps

- The Railway account has a project `capable-mindfulness` with one service `AirlineManagerGamer`, connected to the
  GitHub repository. It has no deployment and no volume. This agent did not create it and does not touch it. The push to
  `main` may start a build there, which the demo does not need and `teardown.ps1` does not remove.
- The role Write for this repository on the package `airline-manager-fleet-service` cannot be checked from here (the
  `gh` token cannot read packages). Without it step 3 stops at that image.
