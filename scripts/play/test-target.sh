#!/usr/bin/env bash
set -euo pipefail

export GITHUB_REPOSITORY_ID=442262866 GITHUB_EVENT_NAME=workflow_dispatch VERSION_CODE=114

check() {
  local expected=$1 result=denied
  if GITHUB_REF="$2" OPERATION="$3" bash scripts/play/check-target.sh >/dev/null; then
    result=allowed
  fi
  if [[ "$result" != "$expected" ]]; then
    echo "Expected $expected for $2 and $3, got $result"
    exit 1
  fi
}

check allowed refs/heads/develop 'Publish Internal'
check denied refs/heads/main 'Publish Internal'
for op in 'Promote to Production' 'Complete Rollout'; do
  check allowed refs/heads/main "$op"
  check denied refs/heads/develop "$op"
  check denied refs/tags/main "$op"
done
for ref in refs/tags/develop refs/heads/Develop refs/heads/feature refs/pull/42/merge; do
  check denied "$ref" 'Publish Internal'
done
check denied refs/heads/develop 'Unknown'
GITHUB_REPOSITORY_ID=1 check denied refs/heads/develop 'Publish Internal'
GITHUB_EVENT_NAME=pull_request check denied refs/heads/develop 'Publish Internal'
VERSION_CODE=invalid check denied refs/heads/develop 'Publish Internal'
