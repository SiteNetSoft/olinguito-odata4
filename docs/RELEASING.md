# Release runbook

Publishing goes through `.github/workflows/release.yml` to the Maven Central Portal. Nothing is released by a plain build.

1. Set the release version in all 63 poms: `mvn -B versions:set -DnewVersion=<version> -DgenerateBackupPoms=false` (versions live only in the root pom and the parent references; do not edit by hand).
2. Run `bin/release-check.sh` (no argument): it must print `version=<version>` and nothing else. It refuses any remaining `-SNAPSHOT` in a pom or the README.
3. Commit the version change, then tag it: `git tag v<version>` (the tag must equal `v` plus the pom version).
4. Push the commit and the tag. The workflow builds, tests, signs, stages, runs `release-check.sh --signatures` and `--staging`, and uploads the bundle as `USER_MANAGED`.
5. Review the deployment in the Central Portal and press Publish. Then publish the draft GitHub release.
6. Set the next development version with `mvn versions:set -DnewVersion=<next>-SNAPSHOT -DgenerateBackupPoms=false`, commit.

The repository secrets `SIGNING_KEY`, `SIGNING_PASSWORD`, `CENTRAL_USERNAME` and `CENTRAL_PASSWORD` must exist before step 4.
