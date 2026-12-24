# Release runbook

Publishing goes through `.github/workflows/release.yml` to the Maven Central Portal. Nothing is released by a plain build.

1. Set the release version: `mvn -B versions:set -DnewVersion=<version> -DgenerateBackupPoms=false`.
   It updates the 67 poms of the default build (versions live only in the root pom and the parent
   references). It misses the following, which must be edited by hand in the same commit, so that
   `grep -r <old-version>` (excluding `target/` and `.git/`) finds nothing afterwards:
   - the 16 `samples/tutorials/*/pom.xml`: the tutorials are a profile-only module, so the reactor
     never sees them; each has its own `<version>` and an `<odata.version>` property;
   - `fit/src/main/java/org/sitenetsoft/olinguito/fit/server/TomcatTestServer.java` (the path of the
     exploded `server-tecsvc-servlet` war under `target/`);
   - `ext/karaf/karaf-fit/src/test/java/org/sitenetsoft/olinguito/osgi/itests/server/CarServiceTest.java`
     (the `mavenBundle` version of the OSGi sample);
   - `docs/site/tutorials/client/read.md` (the dependency snippet).

   `versions:set` also rewrites `project.build.outputTimestamp` in the root pom from
   `${maven.build.timestamp}` to a literal timestamp. That is intended: a fixed timestamp makes the
   release build reproducible. `.mvn/maven.config` exists (even empty) so that Maven anchors
   `${maven.multiModuleProjectDirectory}` at the repository root even when it is started from a module
   directory; the root pom uses it to find `dependency-check-suppressions.xml`.
2. Run `bin/release-check.sh` (no argument): it must print `version=<version>` and nothing else. It refuses any remaining `-SNAPSHOT` in a pom or the README.
3. Commit the version change as `release <version>`, then tag that commit: `git tag v<version> <sha>`
   (the tag must equal `v` plus the pom version). Tag the `release <version>` commit itself, never
   `HEAD` after the "next development version" commit of step 6.
4. Push the commit and the tag. The workflow builds, tests, signs, stages, runs `release-check.sh --signatures` and `--staging`, and uploads the bundle as `USER_MANAGED`.
   When the release commits arrive through a pull request, merge it with a merge commit or a
   fast-forward. A squash or rebase merge rewrites the commits, so the tag would point at a commit
   that is not on the main branch.
5. Review the deployment in the Central Portal and press Publish. Then publish the draft GitHub release.
6. Set the next development version with `mvn versions:set -DnewVersion=<next>-SNAPSHOT -DgenerateBackupPoms=false`, edit the same files as in step 1, and commit `next development version`.
   `versions:set` writes a new literal `project.build.outputTimestamp` again; keep it (on a snapshot
   it only fixes the timestamp of local builds).

The repository secrets `SIGNING_KEY`, `SIGNING_PASSWORD`, `CENTRAL_USERNAME` and `CENTRAL_PASSWORD` must exist before step 4.
