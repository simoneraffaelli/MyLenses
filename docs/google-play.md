# Release MyLenses on Google Play

The [Google Play workflow](../.github/workflows/google-play.yml) runs on manual dispatch in `simoneraffaelli/MyLenses` for `com.raffinato.contactlensreminder`. Choose `develop` for **Publish Internal**. The build, upload signing, Play submission and mapping upload use the same commit on that branch. Choose `main` for **Promote to Production** and **Complete Rollout**. The workflow checks the branch and operation before requesting any environment secrets.

## Public Store candidate

The [Store v1 candidate](store-android.md) uses code 120 (2.0.0) for internal testing. The open test also uses the display name 2.0.0 (code 108). Select the candidate by code 120 when promoting it. Keep `store_v1_enabled` off. Store activation and production distribution require separate approval. Keep all historical `store-pilot.md` markers. The publishing script rejects production operations for those codes. Markers no longer control app navigation.

Document the delayed price comparison launch, delivery to Italy and seller links in the listing. Explain the current “Coming soon” state, geographic rollout, and how to verify access in English under App access. Check [Play transparency](https://support.google.com/googleplay/android-developer/answer/17006354) and [access requirements](https://support.google.com/googleplay/android-developer/answer/15748846), privacy disclosures, optional aggregate clicks and Data safety. Do not promise current availability, target reviewers separately, or assume a previous beta approval covers this rollout. If review requires changes, resolve them before enabling the catalog.

## One-time setup

### Google Cloud and Play Console

Use a Google Cloud project where you can manage service accounts and Workload Identity Federation. The following Bash commands are for **Cloud Shell**. Set the project ID first. Use a new, dedicated pool with only this provider. The trust condition restricts GitHub access to the repository and owner IDs, workflow, branch, event and environment.

```bash
PROJECT_ID="replace-with-your-project-id"
gcloud config set project "$PROJECT_ID"
NUMBER=$(gcloud projects describe "$PROJECT_ID" --format='value(projectNumber)')
gcloud services enable androidpublisher.googleapis.com iam.googleapis.com iamcredentials.googleapis.com sts.googleapis.com
gcloud iam workload-identity-pools create mylenses-play --location=global
gcloud iam workload-identity-pools providers create-oidc github \
  --location=global --workload-identity-pool=mylenses-play \
  --issuer-uri=https://token.actions.githubusercontent.com \
  --attribute-mapping='google.subject=assertion.sub,attribute.environment=assertion.environment' \
  --attribute-condition="assertion.repository_id=='442262866' && assertion.repository_owner_id=='6719190' && assertion.event_name=='workflow_dispatch' && assertion.workflow_ref=='simoneraffaelli/MyLenses/.github/workflows/google-play.yml@'+assertion.ref && ((assertion.ref=='refs/heads/develop' && assertion.environment=='play-internal') || (assertion.ref=='refs/heads/main' && assertion.environment=='play-production'))"
POOL="projects/$NUMBER/locations/global/workloadIdentityPools/mylenses-play"
echo "PLAY_WIF_PROVIDER=$POOL/providers/github"
for ENVIRONMENT in play-internal play-production; do
  ACCOUNT="mylenses-$ENVIRONMENT"
  EMAIL="$ACCOUNT@$PROJECT_ID.iam.gserviceaccount.com"
  gcloud iam service-accounts create "$ACCOUNT"
  gcloud iam service-accounts add-iam-policy-binding "$EMAIL" \
    --role=roles/iam.workloadIdentityUser \
    --member="principalSet://iam.googleapis.com/$POOL/attribute.environment/$ENVIRONMENT"
  echo "$ENVIRONMENT PLAY_SERVICE_ACCOUNT=$EMAIL"
done
```

For an existing installation, locate the provider using the project number in `PLAY_WIF_PROVIDER`. Check its current condition for any additional restrictions. Use `gcloud iam workload-identity-pools providers update-oidc github` with the same location, pool and attribute condition shown above. Leave the issuer, attribute mapping and service account bindings in place.

In **Play Console → Users and permissions**, invite the two printed service account emails for MyLenses only. Give both accounts access to view app information and read the tracks. Grant **Release apps to testing tracks** to the internal account. Grant **Release to production** to the production account. Keep the two identities separate. No service account JSON key is needed.

Check Play App Signing, the registered upload certificate and the internal testers list in Play Console. Use the existing upload keystore. Keep a backup outside GitHub. Verify that the store listing supports the release note locales `it-IT` and `en-US`.

### GitHub

In **Settings → Environments** create the following environments *before* running the workflow. Restrict `play-build` and `play-internal` to the branch `develop` and `play-production` to the branch `main`. Use exact branch names without tag rules. Require a reviewer for `play-production` and consider one for `play-internal`. If you are the only maintainer and reviewer, leave self-review enabled. Protect changes to both branches, the release workflow and scripts. Anyone who can modify workflows on `develop` can potentially access the upload key.

| Environment | Environment variables | Environment secrets |
| --- | --- | --- |
| `play-build` | None | `PLAY_TRANSFER_PASSWORD`, optional `MYLENSES_LOGGLY_TOKEN` |
| `play-internal` | `PLAY_WIF_PROVIDER`, internal `PLAY_SERVICE_ACCOUNT` | `PLAY_TRANSFER_PASSWORD`, `PLAY_KEYSTORE_B64`, `PLAY_STORE_PASSWORD`, `PLAY_KEY_ALIAS`, `PLAY_KEY_PASSWORD` |
| `play-production` | `PLAY_WIF_PROVIDER`, production `PLAY_SERVICE_ACCOUNT` | None |

Use the same random transfer password in the first two environments. Generate a dedicated 32-byte random value with a password manager. The two Play variables come from the Cloud Shell output. Keep all secrets in the listed environments only. Never commit the keystore, passwords or service account credentials.

To enable Loggly, set `MYLENSES_LOGGLY_TOKEN` to a dedicated Loggly customer token for ingestion in the `play-build` environment before **Publish Internal**. The build embeds it in the app, so anyone with the APK can extract it. Keep API credentials out of the app. A missing token skips Loggly and leaves Crashlytics enabled. Promotions reuse the same bundle. Adding or rotating the token requires a new build.

To copy the upload keystore as a single Base64 line on Windows, run the following in a private PowerShell session with your own path, paste directly into the environment secret and clear the clipboard. Base64 is reversible. GitHub secrets are limited to 48 KB.

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes('C:\path\upload.jks')) | Set-Clipboard
```

## Each release

1. Check the highest version code in Play Console across all tracks. Update `app/build.gradle.kts` and add `release-notes/<versionCode>/it-IT.txt` and `en-US.txt` with 1–500 characters each. Review the release PR and its CI results before merging into `develop`.
2. Open **Actions → Google Play → Run workflow**, select `develop`, **Publish Internal** and the exact code, for example `120`. The build runs tests, lint and R8. Only the encrypted bundle and mapping travel between jobs, with one day of artifact retention. A separate runner signs the AAB and checks the version and SHA-256 returned by Play. After Play accepts the edit, the mapping job sends that build’s R8 mapping to Crashlytics.
3. Wait until the build is available. Perform the [upgrade smoke test](../README.md#upgrade-smoke-test) from the current store version without clearing data. Check reminders, stock, history, themes and both eyes. Verify the mapping job and monitor Crashlytics.
4. Once internal testing is complete, review and merge the tested release into `main`. Run **Promote to Production** from `main` with the same code. Check the operation, commit and version before approving the deployment. This reuses the active internal release, including its notes, and requests a 10% rollout. Google review and managed publishing can delay availability.
5. Check Play Console, Android vitals and Crashlytics. When ready, run **Complete Rollout** with the same code and approve it. This requires an active 10% production rollout for that code. Neither production operation builds, signs or uploads an AAB.

## If a run fails

- Check the current Play Console state before retrying, especially after network timeouts. Avoid concurrent edits in Play Console. The workflow fails on a conflicting review, a pending release on the target track or ambiguous internal track identifiers. Resolve those cases in Play Console.
- If only the mapping job failed, rerun **failed jobs** within the artifact retention period. Rebuilding would generate a new mapping ID. Keep the original encrypted artifact and its password until the upload is verified.
- Halt a problematic rollout in Play Console. Ship a corrective build with a higher code that can read the existing database and DataStores. See [data upgrades and recovery](../README.md#data-upgrades-and-recovery).

The [PR checks](../.github/workflows/play-checks.yml) use simulated Play responses and a disposable signing key. They require no production access. The existing **Prepare unsigned release** workflow remains independent.

[Google Play API access](https://developers.google.com/android-publisher/getting_started) · [Workload Identity Federation](https://cloud.google.com/iam/docs/workload-identity-federation-with-deployment-pipelines) · [GitHub environments](https://docs.github.com/en/actions/how-tos/deploy/configure-and-manage-deployments/manage-environments)
