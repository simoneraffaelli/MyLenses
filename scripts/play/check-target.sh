#!/usr/bin/env bash
set -euo pipefail

if [[ "$GITHUB_REPOSITORY_ID" != 442262866 || "$GITHUB_EVENT_NAME" != workflow_dispatch ||
      ! "$VERSION_CODE" =~ ^[1-9][0-9]{0,9}$ ]]; then
  echo "::error::Use a manual MyLenses release with a numeric versionCode."
  exit 1
fi

case "$GITHUB_REF:$OPERATION" in
  'refs/heads/develop:Publish Internal'|\
  'refs/heads/main:Promote to Production'|\
  'refs/heads/main:Complete Rollout') exit 0 ;;
  *) echo "::error::Choose develop for Publish Internal or main for production."; exit 1 ;;
esac
