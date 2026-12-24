#!/usr/bin/env bash
# Release guard for the multi-module reactor. Three modes:
#
#   bin/release-check.sh [TAG]
#       Preflight, before building: refuses a SNAPSHOT version, a TAG that is not v<version>, a README
#       that still advertises a snapshot, and any pom.xml that still declares a -SNAPSHOT version.
#       Prints version=<v> as the last stdout line on success.
#
#   bin/release-check.sh --signatures
#       After `mvn -Prelease -DskipTests verify` (or deploy): every shipped module has a .asc next to its
#       pom and every jar, and, unless it is a pom-packaging module, a main, sources and javadoc jar.
#
#   bin/release-check.sh --staging DIR
#       After a file-repository deploy: DIR holds exactly the shipped artifacts (the root pom plus every
#       shipped module), one version directory each, all of the same version, complete and signed,
#       without maven-metadata.xml*. Add --unsigned to skip the signature checks.
#
# A module is shipped unless it, or a parent directory up to the root, sets maven.deploy.skip=true or
# configures maven-deploy-plugin with <skip>true</skip>. Only lib/ and ext/ are scanned: fit, samples and
# dist are never deployed.
#
# Requires: mvn and JAVA_HOME pointing at a JDK 17+ (preflight only). RELEASE_CHECK_ROOT overrides the
# project root.
set -euo pipefail

ROOT="${RELEASE_CHECK_ROOT:-$(cd "$(dirname "$0")/.." && pwd)}"
GROUP_PATH="org/sitenetsoft/olinguito"

errors=0
err() {
  echo "::error::$*"
  errors=$((errors + 1))
}

# 0 when the module directory $1 is not deployed.
deploy_skipped() {
  local d="$1" pom
  while :; do
    pom="${d}/pom.xml"
    if [[ -f "${pom}" ]]; then
      grep -q '<maven.deploy.skip>true</maven.deploy.skip>' "${pom}" && return 0
      grep -A4 'maven-deploy-plugin' "${pom}" | grep -q '<skip>true</skip>' && return 0
    fi
    [[ "${d}" == "${ROOT}" || "${d}" == "/" ]] && break
    d="$(dirname "${d}")"
  done
  return 1
}

# Own artifactId of a pom (the first one outside the <parent> block).
artifact_id() {
  awk '/<parent>/{p=1} !p && match($0,/<artifactId>[^<]+<\/artifactId>/){s=substr($0,RSTART+12,RLENGTH-25); print s; exit} /<\/parent>/{p=0}' "$1"
}

is_pom_packaging() {
  grep -q '<packaging>pom</packaging>' "$1"
}

# Child module directories listed in the <modules> of $1/pom.xml, ignoring profile-only modules.
child_modules() {
  awk '/<profiles>/{p=1} !p && match($0,/<module>[^<]+<\/module>/){print substr($0,RSTART+8,RLENGTH-17)} /<\/profiles>/{p=0}' "$1/pom.xml"
}

# Prints the directory of every module of the reactor under lib/ and ext/ that is not skipped.
shipped_modules() {
  local base="${1:-}" dir m
  if [[ -z "${base}" ]]; then
    shipped_modules "${ROOT}/lib"
    shipped_modules "${ROOT}/ext"
    return
  fi
  deploy_skipped "${base}" || echo "${base}"
  while IFS= read -r m; do
    dir="${base}/${m}"
    if [[ -f "${dir}/pom.xml" ]]; then
      shipped_modules "${dir}"
    fi
  done < <(child_modules "${base}")
}

finish() {
  if [[ "${errors}" -gt 0 ]]; then
    echo "${errors} problem(s) found"
    exit 1
  fi
}

mode_signatures() {
  local dir target f n=0 id
  while IFS= read -r dir; do
    n=$((n + 1))
    id="$(artifact_id "${dir}/pom.xml")"
    target="${dir}/target"
    shopt -s nullglob
    local poms=("${target}"/*.pom) jars=("${target}"/*.jar)
    shopt -u nullglob
    [[ "${#poms[@]}" -gt 0 ]] || err "${id}: no signed pom in ${target} (was it built with -Prelease?)"
    if ! is_pom_packaging "${dir}/pom.xml"; then
      local main=0 src=0 doc=0
      for f in "${jars[@]}"; do
        case "${f}" in
          */original-*) ;;
          *-sources.jar) src=1 ;;
          *-javadoc.jar) doc=1 ;;
          *) main=1 ;;
        esac
      done
      [[ "${main}" -eq 1 ]] || err "${id}: no main jar"
      [[ "${src}" -eq 1 ]] || err "${id}: no sources jar"
      [[ "${doc}" -eq 1 ]] || err "${id}: no javadoc jar"
    fi
    for f in "${poms[@]}" "${jars[@]}"; do
      # the shade plugin leaves original-<name>.jar behind; it is never deployed
      [[ "$(basename "${f}")" == original-* ]] && continue
      [[ -e "${f}.asc" ]] || err "${id}: missing signature ${f#"${ROOT}"/}.asc"
    done
  done < <(shipped_modules)
  shopt -s nullglob
  local rootasc=("${ROOT}"/target/*.pom.asc)
  shopt -u nullglob
  [[ "${#rootasc[@]}" -gt 0 ]] || err "root pom: no signature in ${ROOT}/target"
  [[ "${n}" -gt 0 ]] || err "no shipped module found under ${ROOT}"
  finish
  echo "Signatures OK (${n} shipped modules and the root pom)"
}

mode_staging() {
  local staging="$1" signed="$2" base="$1/${GROUP_PATH}"
  local expected=() dir id d vdir f versions=() files
  expected+=("$(artifact_id "${ROOT}/pom.xml")")
  while IFS= read -r dir; do
    expected+=("$(artifact_id "${dir}/pom.xml")")
  done < <(shipped_modules)

  if [[ ! -d "${base}" ]]; then
    err "missing artifact directory ${base}"
    finish
  fi
  while IFS= read -r f; do err "maven-metadata present: ${f}"; done \
    < <(find "${staging}" -name 'maven-metadata.xml*')

  # Nothing but org/sitenetsoft/olinguito may sit on the group path (Central would reject or, worse, accept it).
  while IFS= read -r f; do
    case "${f#"${staging}"/}" in
      org|org/sitenetsoft|org/sitenetsoft/olinguito) ;;
      *) err "unexpected entry outside ${GROUP_PATH}: ${f#"${staging}"/}" ;;
    esac
  done < <(find "${staging}" -mindepth 1 -maxdepth 3 | sort)
  while IFS= read -r f; do
    [[ -d "${f}" ]] || err "unexpected file next to the artifact directories: ${f#"${staging}"/}"
  done < <(find "${base}" -mindepth 1 -maxdepth 1 -not -type d)
  # Every staged artifact file needs a checksum beside it (.sha1 or .md5); Maven does not checksum .asc files.
  while IFS= read -r f; do
    [[ -e "${f}.sha1" || -e "${f}.md5" ]] || err "missing checksum for ${f#"${staging}"/}"
  done < <(find "${staging}" -type f -not -name '*.asc' -not -name '*.sha1' -not -name '*.md5' -not -name '*.sha256' -not -name '*.sha512')

  local present=()
  shopt -s nullglob
  for d in "${base}"/*/; do present+=("$(basename "${d}")"); done
  shopt -u nullglob
  for id in "${present[@]}"; do
    [[ " ${expected[*]} " == *" ${id} "* ]] || err "unexpected artifact ${id}"
  done

  for id in "${expected[@]}"; do
    d="${base}/${id}"
    if [[ ! -d "${d}" ]]; then
      err "missing artifact ${id}"
      continue
    fi
    local vdirs=("${d}"/*/)
    if [[ "${#vdirs[@]}" -ne 1 || ! -d "${vdirs[0]}" ]]; then
      err "${id}: expected exactly one version directory"
      continue
    fi
    vdir="${vdirs[0]%/}"
    versions+=("$(basename "${vdir}")")
    shopt -s nullglob
    local poms=("${vdir}/${id}"-*.pom) jars=("${vdir}/${id}"-*.jar)
    shopt -u nullglob
    [[ "${#poms[@]}" -gt 0 ]] || err "${id}: missing pom"
    files=("${poms[@]}" "${jars[@]}")
    # A jar module ships main, sources and javadoc. Pom-only modules have no jar at all.
    local main=0 src=0 doc=0
    for f in "${jars[@]}"; do
      case "${f}" in
        *-sources.jar) src=1 ;;
        *-javadoc.jar) doc=1 ;;
        *) main=1 ;;
      esac
    done
    if [[ "${#jars[@]}" -gt 0 ]]; then
      [[ "${main}" -eq 1 ]] || err "${id}: missing main jar"
      [[ "${src}" -eq 1 ]] || err "${id}: missing sources jar"
      [[ "${doc}" -eq 1 ]] || err "${id}: missing javadoc jar"
    elif [[ "${id}" != "$(artifact_id "${ROOT}/pom.xml")" ]]; then
      # not the root: it must be a pom-packaging module, otherwise a jar went missing
      local mdir pomfile ok=0
      while IFS= read -r mdir; do
        pomfile="${mdir}/pom.xml"
        [[ "$(artifact_id "${pomfile}")" == "${id}" ]] && is_pom_packaging "${pomfile}" && ok=1
      done < <(shipped_modules)
      [[ "${ok}" -eq 1 ]] || err "${id}: no jars staged but the module is not pom packaging"
    fi
    if [[ "${signed}" -eq 1 ]]; then
      for f in "${files[@]}"; do
        [[ -e "${f}.asc" ]] || err "missing signature ${f#"${staging}"/}.asc"
      done
    fi
  done

  if [[ "${#versions[@]}" -gt 0 ]] && [[ "$(printf '%s\n' "${versions[@]}" | sort -u | wc -l)" -ne 1 ]]; then
    err "mixed versions: $(printf '%s\n' "${versions[@]}" | sort -u | paste -sd' ')"
  fi
  finish
  echo "Staging layout OK (${#expected[@]} artifacts, version ${versions[0]})"
}

mode_preflight() {
  local tag="${1:-}" version pom attrs
  version="$(mvn -q -f "${ROOT}/pom.xml" org.apache.maven.plugins:maven-help-plugin:3.4.0:evaluate -Dexpression=project.version -DforceStdout)" || version=""
  if [[ -z "${version}" ]]; then
    echo "::error::Could not read the project version with Maven."
    exit 1
  fi
  if [[ "${version}" == *-SNAPSHOT ]]; then
    err "Refusing to release a SNAPSHOT version (${version})."
  fi
  if [[ -n "${tag}" && "${tag}" != "v${version}" ]]; then
    err "Tag ${tag} does not match the POM version ${version}."
  fi
  if [[ ! -f "${ROOT}/README.md" ]]; then
    err "README.md not found."
  elif grep -qE -- '-SNAPSHOT|nothing is published yet' "${ROOT}/README.md"; then
    err "README.md still advertises a snapshot."
  fi
  # versions:set can miss modules outside the reactor and profile-only modules: scan every POM.
  local shown=0
  while IFS= read -r pom; do
    shown=$((shown + 1))
    [[ "${shown}" -le 10 ]] && err "${pom#"${ROOT}"/} still declares a -SNAPSHOT version."
  done < <(find "${ROOT}" \( -name target -o -name .git -o -name .worktrees -o -name .superpowers -o -name node_modules \) -prune \
    -o -name pom.xml -type f -print | xargs -r grep -l -- '-SNAPSHOT' | sort)
  [[ "${shown}" -le 10 ]] || echo "::error::... and $((shown - 10)) more POMs declaring a -SNAPSHOT version."
  finish
  echo "version=${version}"
}

case "${1:-}" in
  --signatures) mode_signatures ;;
  --staging)
    [[ -n "${2:-}" ]] || { echo "usage: release-check.sh --staging DIR [--unsigned]"; exit 2; }
    signed=1
    [[ "${3:-}" == "--unsigned" ]] && signed=0
    mode_staging "$2" "${signed}"
    ;;
  -h|--help) sed -n '2,24p' "$0" ;;
  *) mode_preflight "${1:-}" ;;
esac
