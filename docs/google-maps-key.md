# Using your own Google Maps key with Flightradar24

If the map stays blank after patching, create your own Google Maps key and pass it to the
**Unlock Business Premium** patch through its `mapsApiKey` option. If the map already
renders, leave the option empty.

The key only affects the Google base map. The open data, weather radar and bookmarks
patches do not need one.

## What the key must allow

| Setting | Value |
|---|---|
| API | Maps SDK for Android (`maps-android-backend.googleapis.com`) |
| Package name | `com.flightradar24free` |
| SHA-1 certificate | `4A:90:E9:93:60:80:65:6F:37:5C:3A:1F:B2:1D:42:20:3C:4A:B1:9E` |

The SHA-1 is **Flightradar24's original certificate**, not the one your patched APK is signed
with. The patch makes the app report the original certificate, so that is the one the Maps
SDK should present to Google.

You can also allow the certificate that signs your patched APK, as a fallback in case the
spoof does not work on your Android version. Read its SHA-1 from an APK you have already
patched (`apksigner` is part of the Android SDK build tools):

```sh
apksigner verify --print-certs flightradar24-patched.apk
```

Google requires a billing account on the project even though it
[lists Maps SDK usage as free](https://developers.google.com/maps/billing-and-pricing/pricing).
Check the current pricing before you enable it.

## Option 1: Google Cloud console

1. Open the [Google Cloud console](https://console.cloud.google.com/) and create a project.
2. Under **Billing**, link the project to an open billing account.
3. Under **APIs & Services > Library**, enable **Maps SDK for Android**. The Map Tiles API and
   the Maps JavaScript API are different products and will not work.
4. Under **APIs & Services > Credentials**, choose **Create credentials > API key**.
5. Edit the key. Under **Application restrictions** choose **Android apps** and add the package
   name and SHA-1 from the table above. Add your own signing certificate as a second entry if
   you want the fallback.
6. Under **API restrictions** choose **Restrict key** and select only **Maps SDK for Android**.
7. Save and copy the key.

## Option 2: gcloud

Install the [Google Cloud CLI](https://cloud.google.com/sdk/docs/install), then sign in and
find your billing account. Its `OPEN` column must say `True`:

```sh
gcloud auth login
gcloud billing accounts list
```

Create the project, link billing and enable the APIs. Project ids are globally unique, so
choose your own:

```sh
PROJECT_ID=your-unique-project-id
BILLING_ACCOUNT=XXXXXX-XXXXXX-XXXXXX

gcloud projects create "$PROJECT_ID"
gcloud billing projects link "$PROJECT_ID" --billing-account="$BILLING_ACCOUNT"
gcloud services enable apikeys.googleapis.com maps-android-backend.googleapis.com \
  --project="$PROJECT_ID"
```

Create the restricted key:

```sh
gcloud services api-keys create --project="$PROJECT_ID" \
  --display-name="fr24-android" \
  --allowed-application=sha1_fingerprint=4A:90:E9:93:60:80:65:6F:37:5C:3A:1F:B2:1D:42:20:3C:4A:B1:9E,package_name=com.flightradar24free \
  --api-target=service=maps-android-backend.googleapis.com
```

For the fallback, repeat `--allowed-application` with your own certificate's SHA-1.

Save the key to a file only you can read:

```sh
KEY_NAME=$(gcloud services api-keys list --project="$PROJECT_ID" \
  --filter="displayName=fr24-android" --format="value(name)")
(umask 077; gcloud services api-keys get-key-string "$KEY_NAME" \
  --format="value(keyString)" > ~/fr24-maps-key)
```

To change the allowed certificates later, use `gcloud services api-keys update "$KEY_NAME"`.
It replaces the restrictions, so pass every `--allowed-application` and the `--api-target`
again, not only the new one.

## Patch with the key

**Morphe Manager:** open the options of **Unlock Business Premium**, paste the key into
**Google Maps API key**, then patch and install.

**Command line** (the command may be called `morphe-desktop` or `morphe-cli`):

```sh
morphe-cli patch -p patches.mpp \
  -e "Unlock Business Premium" -O mapsApiKey="$(cat ~/fr24-maps-key)" \
  -o flightradar24-patched.apk flightradar24.apkm
```

The key can be extracted from the patched APK. Do not share that APK, and do not commit the
key.

## If the map is still blank

Wait a few minutes first: new keys and restriction changes take time to apply, and the map can
take a while to draw on a slow connection. Then read the log while opening the map:

```sh
adb logcat | grep -iE "Google Maps|Authorization failure|Android Application|FlightradarHelper"
```

* **Authorization failure showing your key:** add the SHA-1 and package from the message to the
  key, and check that billing is active and Maps SDK for Android is enabled.
* **Authorization failure showing another key:** the option was not applied. Patch again from
  the original APK with `mapsApiKey` set.

Remove the key from the log before posting it anywhere.
