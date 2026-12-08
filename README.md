# IDM Clone for Android

The phone twin of the IDM Clone desktop app: same name, same icon, same folders, same history.
Plain native Android (Java, Gradle) - **no Capacitor, no WebView**. Built by GitHub Actions.

## Build
1. Put the contents of this folder in the root of your GitHub repo (keep the folders: `app/`, `.github/`, ...).
   Delete the old files of the Capacitor version (`app.js`, `index.html`, `style.css`, `package.json`, `capacitor.config.json`,
   `patch-android.js`, the loose `*.java` / `*.xml` files, and the old `.github/workflows/build-apk.yml` is simply replaced).
2. Push to `main`. Actions -> **Build APK** -> download **idm-clone-android-apk** -> install `app-debug.apk`.
3. Optional: repo secret `DEBUG_KEYSTORE_BASE64` keeps the same signature, so new builds install over old ones.
   The application id is still `com.linkrouter.app`, so this build also installs over the old Link Router.

## The screens
- **Home**: paste a link (or just copy one - it fills in), Video/Audio, quality, **Save to** folders, Download.
  Running downloads (with progress and Cancel), "Detect copied links", failed list (Retry / Retry all / Remove), recent downloads.
- **History**: everything from the phone and the PC, filter All / Saved / Failed. "Download here" fetches a PC download on the phone.
- **Settings**: groups that open when tapped - Folders, Video & audio, Playlists & clips, Subtitles & extras, SponsorBlock,
  Speed & network (new), Apps, Engine, Advanced.

## Folders (synced with the PC)
The list of folder **names** is the same on phone and PC. Add, rename, delete or re-order on one device and the other follows
(3-way merge, nothing comes back from the dead). On the phone a name is a sub-folder of Movies (videos) / Music (audio), or of the
folder you picked under Settings > Folders. On the PC it is a folder in your list; new names are made inside your main Save-to folder.
**+ New folder** is always the last item of the list (Home, folder editor, sidebar card, PC on-video picker).

## Sidebar button
Add **Download video** (same icon) to your sidebar / Edge panel and turn on IDM Clone under Accessibility.
It shows the folder card; **+ New folder** at the end asks for a name, then downloads into it.

## Sync
Do `SETUP-FIREBASE.txt` once, then Settings > Sync with PC, same email + password as the PC app.

## Changing the name
`app/src/main/res/values/strings.xml` (`app_name`). The icon files are in `app/src/main/res` (`mipmap-*`, `drawable-*`, `drawable-nodpi/logo.png`).

## Update 2
- **One row per video** in Home > Recent and History: a video saved on the phone AND the PC is one row ("Saved on This phone, PC") and
  shows **Open**, so "Download" only appears for videos that are not on this phone. The button sits beside the title.
- History has filters (All / Saved / Not here / Failed) and **Sort** (newest, oldest, A-Z, Z-A, saved on).
- Downloads from the PC go into the folder with the **same name**; a video you saved before goes to the same folder again.
- Icons on the bottom bar, Download and Paste; the sidebar entry **Download video** has its original teal icon back.
- New colours: Light (default), Dark or same-as-phone (Settings > Appearance).
- Settings > Sync with PC: choose what to sync, **Back up now** / **Restore...** (this phone's settings are a separate backup from the PC's).
