# Kid Local TV

A simple, kid-friendly video player for **Android TV**. It plays videos from shared folders on your home network (NAS, Windows PC or Mac) **without copying them to the TV**, so it works fine on TVs with little storage. You can also upload videos to the TV itself.

Everything is set up on the TV with the remote, including the network folder; a phone is optional. Once it's set up, the app opens straight into full-screen playback of a random video in about a second. The remote's arrow keys are the only controls there are, and a parent PIN protects the settings: daily watch time, breaks and bedtime.

<p align="center"><img src="docs/images/tv-shuffle.png" width="820" alt="Kid Local TV playing a video in shuffle mode"></p>

> **About the images:** The TV-screen pictures in this README are illustrations. They're drawn to match the app's real layouts, colours and text (`activity_setup.xml`, `activity_player.xml`, `strings.xml`), and the "videos" in them are placeholder art. The [web page](#2-add-videos-from-a-phone-or-computer) screenshot is a real capture of the page the app serves, connected to two test SMB shares.

---

## Features at a glance

| | |
|---|---|
| 🛠 **One-time setup on the TV** | Type the network folder with the remote and the TV's keyboard. Or open the address / QR code the TV shows on a phone or computer. |
| 📡 **Network folders (SMB)** | Add `192.168.1.20/Videos` (or `smb://nas/Videos`, `\\nas\Videos`) and the TV **streams** from it. Nothing is copied, so the TV only stores a tiny file list. |
| 🎞 **Plays almost anything** | [LibVLC](https://www.videolan.org/vlc/libvlc.html) decodes MP4, MKV, AVI/DivX/Xvid, WMV, MPEG-2, HEVC, VP9, AV1, AC3/DTS audio and more, using hardware decoding when the TV supports the codec. |
| ▶️ **Instant playback** | Every launch after setup goes straight to full screen and plays a random video after about 1 s. ▲/▼ switch in 0.2–0.4 s, because the next videos are already loaded. |
| 🔀 **Shuffle mode** | ▼ plays another random video from the *whole* library, whatever folder or file order. ▲ goes back to the previous video. |
| 📺 **Series mode** | ▶ locks onto the current video's folder. ▲ / ▼ then step through its episodes in order. |
| 🔖 **Resume** | Each time ▲/▼ switches videos, the spot in the video you left is saved. That video resumes there next time. |
| 👪 **Parental controls** | Daily watch time, breaks, and bedtime hours, set on the TV behind a parent PIN. When time is up, a resting train replaces the video. |
| 🚚 **Driving game** | A video watched to its end earns a few minutes of driving a dump truck, excavator, low-bed truck or tanker with the remote. |
| 🚂 **Train loading screen** | While a video opens, a full-screen train rolls by instead of a black screen. |

<p align="center"><img src="docs/images/diagram-flow.png" width="900" alt="Setup flow: first launch shows an address, add videos from a phone, later launches play immediately"></p>

---

## How it works

### 1. First launch: set up a video source

When the library is empty, the app opens the setup screen. It offers two ways to add videos:

- **Add a network folder on the TV** (the first button): everything with the remote, see below.
- **Or use a phone or computer**: the TV starts a small web server on port `8080` and shows its address and a QR code (section 2). This way is also for uploading files to the TV.

<p align="center"><img src="docs/images/tv-setup.png" width="820" alt="Setup screen with the address and QR code"></p>

The count updates live as videos are found. Once there's at least one video, **Start watching** becomes available. From then on the app skips this screen. Later, the same screen is under **Parent settings → Manage videos**.

#### Network folders on the TV

The **Network folders** screen (from the setup screen, or **Parent settings → Network folders**) has a form on the left and the folders already added on the right.

1. Press OK on a field to type with the TV's on-screen keyboard; ▲ ▼ move between the fields.
2. **Address**: `192.168.1.20/Videos` is enough (`smb://` is added). `smb://nas/Videos`, `\\nas\Videos` and the other forms in the table below work too.
3. **Username** and **Password**: leave the username empty for a guest share.
4. **Series name** (optional): leave it empty and each folder in the share becomes a series.
5. **Connect and add**: the TV logs in and lists the videos at once, then shows *Added: N videos in M folders*. If it can't connect, it shows why (for example a wrong password), keeps what you typed so you can fix it, and doesn't save the folder.

Each added folder shows its address, its login, a green / red / orange dot (OK / failed / scanning) and its video count, with **Rescan** and **Remove** (press Remove twice). Removing a folder never touches the share.

### 2. Add videos from a phone or computer

Open the address shown on the TV (or scan the QR code).

<p align="center"><img src="docs/images/web-import.png" width="560" alt="The web page served by the TV, with two network folders added"></p>
<p align="center"><sub>Real screenshot. The two shares listed are local test servers, which is why they show 127.0.0.1.</sub></p>

#### Network folders (recommended: uses no TV storage)

Paste a shared folder, and add a login if the share needs one. All of these forms work:

| You paste | Means |
|---|---|
| `smb://nas/Videos` | Whole share. Its top-level folders become series. |
| `smb://nas/Videos/Ocean Friends` | One folder. It becomes the series "Ocean Friends", and its sub-folders become their own series. |
| `\\nas\Videos\Ocean Friends` | Same, Windows style. `//nas/Videos` (macOS / Linux style) works too. |
| `smb://mum:secret@192.168.1.20:445/Videos` | Login and port inside the link. You can use the separate login fields instead. |

<p align="center"><img src="docs/images/diagram-network.png" width="900" alt="Network folders stream: the NAS share is read on demand through a loopback stream server into LibVLC"></p>

- **Nothing is copied.** The TV saves the link, the login and a small list of file names (a few KB). Each video is read from the share while it plays, and seeking and resume work as usual. LibVLC opens the share with its own native SMB client, which needs little CPU; the app's loopback stream server (smbj) is the fallback for shares that client can't open.
- **Fast start.** The app starts from the cached file list, so launch is instant. It then re-checks each share in the background (at most every 10 minutes) to pick up new episodes.
- **Share switched off?** Its videos are skipped, and anything else in the library keeps playing. If a whole series is offline, playback returns to shuffle mode.
- **Rescan / Remove** buttons are on the TV's Network folders screen and on the web page. Removing a network folder never touches the share.
- Works with SMB 2 and 3 shares: Windows, macOS file sharing, Samba, Synology, QNAP, TrueNAS and others. Guest shares need no login. NAS housekeeping folders such as `@eaDir` and `#recycle`, and hidden files, are ignored.
- The login is stored in the app's private storage on the TV, so the app can play the videos later. Re-adding a share with a wrong password keeps the previous, working login.

#### Copying to the TV (optional: uses TV storage)

- **Upload files or whole folders** from the browser. Type a *folder / series name* first, or pick a folder so each file's sub-folder becomes its series.
- **Download a direct `http://…/video.mp4` link** to the TV.
- See and delete what's stored on the TV in the last section of the page.

**Folders are series.** Files inside a folder play in *natural* name order, so `Episode 2` comes before `Episode 10`.

### 3. Every launch after: straight to playback

The app opens full screen and starts a random video in **shuffle mode**. A small card shows the current mode, the title, and where it sits in its folder, then fades after a few seconds.

- **About 1 s to the first picture.** Each time the library loads, the app picks the video for the next start and saves it. On launch it plays that video at once, while the library loads in the background (▲/▼ work as soon as it's in, after about half a second).
- **Train loading screen.** While a video opens, a full-screen train with a bear driver rolls through the hills instead of a black screen. It fades out when the video starts.
- **Instant ▲/▼.** While a video plays, the app opens the next videos in the background, muted and paused: 5 videos in shuffle mode (the previous one and the next random picks), the next 3 and previous 2 episodes in series mode. Switching to one takes 0.2–0.4 s. A video that isn't ready yet starts loading only once the presses stop, so a fast run of ▲/▼ stays smooth. Preloading pauses when the TV is low on memory.

<p align="center"><img src="docs/images/diagram-modes.png" width="900" alt="Shuffle mode jumps across the whole library; series mode steps through one folder"></p>

#### Shuffle mode

- ▼ picks **another random video from the entire library**, local and network videos alike.
- ▲ goes back to the **previous video**, the one that played before. ▼ then returns the way you came, and after that picks new random videos.
- A "shuffle bag" makes sure every video plays once before any repeats, and the video that's playing never comes up again straight away.
- When a video ends, another random one starts.

#### Series mode

Press **▶** while something is playing to switch to series mode for that video's folder.

- **▲** goes to the **previous** episode and **▼** to the **next** one. Both wrap around at the ends of the folder.
- When an episode ends, the next one starts automatically.
- Press **◀** to go back to shuffle mode.

<p align="center"><img src="docs/images/tv-series.png" width="820" alt="Series mode on screen, with the 'Series mode: Ocean Friends' notice"></p>

#### The driving game

A video watched to its end fills the truck's fuel tank (10 minutes of driving by default), and a *Press Back to drive* badge shows. **Back** then opens a very simple 3D driving game: the road goes on by itself, the child steers, changes vehicle, honks and knocks the toy cars ahead off the road. Driving uses up the fuel and counts as watch time. When the tank is empty the vehicle rolls to a stop and the app returns to the videos; **Back** earlier keeps the fuel left. Breaks, bedtime and the daily limit close the game as they stop videos. The chosen vehicle is remembered.

### 4. Resume where you left off

<p align="center"><img src="docs/images/diagram-resume.png" width="900" alt="Position is saved when switching videos and restored later"></p>

- Every ▲ / ▼ switch saves the current position of the video **being left**.
- When that video plays again, in either mode, it starts from the saved spot. This works for network videos too.
- Positions within the first 5 s or the last 15 s aren't kept, so a finished video starts fresh.
- Leaving the app (Home) also saves the current spot.

---

## Supported formats

Playback uses **LibVLC 3.7** (from VideoLAN, the VLC engine). For each video it tries the TV's hardware decoder (MediaCodec) first and falls back to software decoding (libavcodec) when the hardware can't handle the codec.

| Containers | `mp4 m4v mkv webm mov avi divx wmv asf flv f4v ts m2ts mts vob mpg mpeg m2v 3gp 3g2 ogv ogm rm rmvb dv mxf nut wtv dvr-ms ivf …` |
|---|---|
| Video codecs | H.264, H.265/HEVC, VP8, VP9, AV1, MPEG-1/2/4, DivX/Xvid, WMV 7/8/9, VC-1, Theora, RealVideo, ProRes, DV, MJPEG, and more |
| Audio codecs | AAC, MP3, AC3/E-AC3, DTS, FLAC, Opus, Vorbis, WMA, PCM, and more |

Software decoding of high-resolution HEVC or AV1 can be too slow on low-end TV boxes. If a file stutters, H.264 MP4 at 1080p is the safest choice. A file that can't be played is skipped with a short notice.

---

## Remote control

<p align="center"><img src="docs/images/diagram-remote.png" width="900" alt="Remote control reference"></p>

| Button | Shuffle mode | Series mode |
|---|---|---|
| ▲ Up | Previous video | Previous episode in folder |
| ▼ Down | Another random video | Next episode in folder |
| ▶ Right | Switch to series mode | (stays in series mode) |
| ◀ Left | (stays in shuffle mode) | Switch to shuffle mode |
| OK / Play-Pause | Pause / resume | Pause / resume |
| **Hold OK** or Menu | Open **Parent settings** (PIN) | Open **Parent settings** (PIN) |
| Back | Opens the driving game once it is earned; otherwise stays on this screen (the kids' home screen) | Same as in shuffle mode |
| Channel ▲▼, ⏮ ⏭ | Same as ▲▼ | Same as ▲▼ |
| ⏪ ⏩ | Seek −/+ 10 s | Seek −/+ 10 s |

Inside the driving game:

| Button | Action |
|---|---|
| ◀ / ▶ | Steer (hold) |
| ▲ / ▼, Channel ▲▼ | Next / previous vehicle |
| OK | Horn, and the vehicle does its action |
| Menu | Open **Parent settings** (PIN) |
| Back | Back to the videos; the fuel left is kept |

A game controller or steering wheel can steer too.

<p align="center"><img src="docs/images/tv-paused.png" width="640" alt="Paused playback"></p>

**Parent settings** (hold OK, then the PIN) has **Manage videos**, which reopens the setup screen and its web page, so you can add network folders or upload videos. Press *Back to watching* to carry on with the same video.

---

## Parental controls

Hold OK (or press Menu) and enter the parent PIN. The first time, you choose the 4-digit PIN there. Enter digits with the number keys, or with ▲ ▼ (change the number) and ◀ ▶ (move). After 5 wrong tries the PIN screen waits 60 s.

The **Parent settings** screen shows:

- at the top, a status chip: *Videos are allowed now* (green), *Break until …* (orange), *Today's time is used up* (red) or *Bedtime until …* (blue);
- **Today**: the minutes watched, with a bar towards the daily limit (red when it is used up);
- a row of buttons: **＋ 15 min now**, **↺ Reset today**, **Manage videos**, **Network folders**, **Change PIN**, **Back to videos** (◀ ▶ move between them);
- two cards, **Watch time and breaks** and **Bedtime**: ▲ ▼ pick a setting, ◀ ▶ change its value. Every change is saved at once. Settings that do nothing right now (break length with breaks off, bedtime times with bedtime off) are dimmed.

| Setting | What it does |
|---|---|
| Daily watch time | Off, or 15 min to 4 h. Only time a video is really playing counts. When it is used up, the train goes to sleep until the next day. |
| Break after watching / Break length | For example a 10 min break after 30 min. A countdown shows when videos come back. A pause at least one break long (video paused, TV off) counts as the break. |
| Bedtime, starts / ends | For example 20:30 to 07:00. The train sleeps under the moon until bedtime ends. |
| ＋ 15 min now | Lets the child watch 15 more minutes, whatever the rules say (it also ends a break). That time counts for the day, but not towards the next break. |
| ↺ Reset today | Starts today over: 0 minutes watched, and no break due or running. Bedtime still applies. |
| Driving game per video | Off, or 5 to 30 min of driving for each video watched to its end (default 10). |
| ⛽ Fuel game now | A parent fills the tank without a video. |
| Change PIN | Choose a new PIN. |

While a rest screen is up, the remote does nothing except **hold OK / Menu** for the parent. A forgotten PIN is reset by clearing the app's data (*Settings → Apps → Kid Local TV → Clear data*); that also removes the saved shares and positions.

These rules only work inside the player. They don't stop someone from leaving it with the Home button; for that, set Kid Local TV as Home (below) or use the TV's own child lock.

---

## Install on Android TV

### Get the APK

**Option A: GitHub Actions.** Every push runs [`.github/workflows/build.yml`](.github/workflows/build.yml), which runs the unit tests and builds the APKs. Download the `kid-local-tv-apk` artifact from the workflow run.

**Option B: build locally.** You need JDK 17 and the Android SDK, or Android Studio:

```bash
./gradlew assembleDebug
```

Because LibVLC includes native code, the build makes one APK per CPU type plus a universal one, in `app/build/outputs/apk/debug/`:

| APK | Use it for | Size (approx.) |
|---|---|---|
| `app-armeabi-v7a-debug.apk` | **Most Android TVs and sticks.** Many run 32-bit Android even on 64-bit chips. | ~30 MB |
| `app-arm64-v8a-debug.apk` | 64-bit TVs such as NVIDIA Shield, Chromecast with Google TV, newer boxes | ~30 MB |
| `app-universal-debug.apk` | Any device, if you're not sure | ~100 MB |
| `app-x86*-debug.apk` | Emulators / x86 boxes | ~30 MB |

If the device refuses an APK with "App not installed", try the other ARM build, or the universal one.

### Sideload it

1. On the TV, turn on **Developer options**: *Settings → Device Preferences → About*, then select *Build* 7 times. Then turn on **USB debugging** (or **Network debugging**).
2. From a computer on the same network:

   ```bash
   adb connect <tv-ip-address>
   ```

   ```bash
   adb install -r app-armeabi-v7a-debug.apk
   ```

3. Optional, but it makes the app start much faster on slow TVs:

   ```bash
   adb shell cmd package compile -m speed -f com.kidlocaltv
   ```

   Android compiles a sideloaded app only later, when the TV is idle. Until then the app runs in the
   interpreter: on a 1 GB Skyworth TV, loading a 2,400-video library took 3 s instead of 0.3 s. Run it
   again after every update.

4. **Kid Local TV** appears in the TV's apps row.

Alternatively, copy the APK to a USB stick or cloud drive and open it with a file manager app on the TV.

> The release build is signed with the debug key so it can be sideloaded as-is. Set up your own signing config before distributing it.

### Optional: use Kid Local TV as Home

The player can also be selected as the Android default Home app. After installing it, use the device's
default-home settings, or run `adb shell cmd package set-home-activity com.kidlocaltv/.ui.PlayerActivity`.
Home then opens the player and its existing video library. Selecting a different Home app reverses this.
Some TVs route their remote's Home button or startup through vendor settings and require separate setup.
While selected as default Home, the app also requests to open its player on the system's boot-completed
broadcast. Vendor firmware can suppress that broadcast or override the startup screen, and newer Android
versions can restrict background activity launches, so startup behavior must be checked on the actual TV.

Playback pauses when a focusable overlay, such as a parental-control lock screen, takes focus. It resumes
when focus returns if it was playing before the overlay appeared; a manually paused video stays paused.

---

## Diagnostic journal

To find out afterwards why the app stopped, it keeps a small record on the device. Nothing is sent anywhere, and there is no screen for it.

- `files/journal.log`: one line per event. App starts (with how the previous run ended), screens opening and closing, `user_leave` (Home, or the app opening another screen), memory warnings, video file names that started or failed, game open / close / failure, and uncaught Java exceptions with their stack trace. It stays under about 200 KB; the older half is dropped when it fills up.
- `files/heartbeat`: the latest state, rewritten every 30 s: time, screen in front, video file name, free memory and the app's memory.

Only file names are recorded, never folder paths, addresses or logins. Read them from a debug build:

```bash
adb shell run-as com.kidlocaltv cat files/journal.log
```

```bash
adb shell run-as com.kidlocaltv cat files/heartbeat
```

A line is `date time pid=… up=… event key=value …`, where `up` is the seconds since the device started. In a `start` line, `ended` says how the previous run ended:

| `ended` | Meaning |
|---|---|
| `crash` | A Java exception; the `crash` line above has it |
| `left` | No screen of the app was visible any more (Home, another app, standby), then the process ended |
| `died_in_front` | The app was still on screen and no exception was recorded: a native crash (LibVLC, WebView), the system stopping it, a force stop or app update, or the TV losing power |
| `unknown` | Nothing is known, for example on the first run |

`device_restarted=yes` means the TV itself restarted in between.

---

## Project layout

```
app/src/main/java/com/kidlocaltv/
├── core/                    # Pure Kotlin, unit tested on the JVM
│   ├── PlaybackNavigator.kt # shuffle / series logic, shuffle bag, wrap-around
│   ├── VideoLibrary.kt      # folder scan, grouping, natural sort, supported extensions
│   ├── Video.kt             # a video: local file or network (SMB) location
│   ├── NaturalOrder.kt
│   ├── KidsRules.kt         # parental rules: daily limit, breaks, bedtime, parent's extra time
│   └── ResumePolicy.kt      # when to keep / clear saved positions
├── server/                  # Pure JVM (no Android APIs), tested against real SMB servers
│   ├── ImportServer.kt      # web page API: uploads, network folders, downloads, delete
│   ├── NetworkSources.kt    # saved SMB shares + cached file lists, background rescans
│   ├── SmbStreamServer.kt   # loopback HTTP server: streams SMB files with Range/seek support
│   ├── SmbSource.kt         # smbj wrapper: login, recursive listing, random-access reads
│   ├── SmbLink.kt           # parses smb://, \\server\share and //server/share links (and short TV input)
│   ├── SmbDirect.kt         # smb:// URL + login options for LibVLC's native SMB client
│   ├── PrefetchInputStream.kt # read-ahead for the loopback stream server
│   └── NetworkInfo.kt       # TV's LAN address
├── data/AppPrefs.kt         # setup flag, library location, saved positions, next start video
├── diag/                    # the diagnostic journal
├── data/KidsStore.kt        # parental rules, watch time, PIN (salted hash)
├── game/
│   ├── GameScene.kt         # what the game screen needs from the picture
│   └── WebScene.kt          # the game page in a WebView
└── ui/
    ├── PlayerActivity.kt    # launcher, LibVLC full-screen player, remote handling
    ├── SetupActivity.kt     # first run + "Manage videos"
    ├── SourcesActivity.kt   # add / rescan / remove network folders on the TV
    ├── ParentActivity.kt    # PIN, parental settings
    ├── GameActivity.kt      # driving game: fuel, rules, remote keys
    ├── VlcEngine.kt         # one LibVLC for the process; players released in the background
    ├── TrainLoadingView.kt  # the train scene: loading, break, night
    ├── Preloader.kt         # keeps the next videos ready for instant Up/Down
    └── QrCode.kt
app/src/main/assets/web/index.html   # the web page
app/src/main/assets/game/index.html  # the driving game
```

The driving game is one self-contained WebGL page (no libraries, no network) shown in a WebView; the app owns the fuel, the rules and the remote keys. Open `app/src/main/assets/game/index.html` in a desktop browser for a preview with a pretend video and an on-screen remote, or add `#tv=1` for the game alone, driven with the keyboard. Because old TVs cannot update their WebView, keep the page's script to ES2015. The game needs a system WebView with WebGL; without one the app says so and returns to the videos.

Run the unit tests:

```bash
./gradlew testDebugUnitTest
```

### Notes

- The web page only runs while the setup / manage screen is open. It has **no password**, so anyone on the same network can reach it during that time.
- The stream server listens on `127.0.0.1` only, so other devices on the network can't reach it.
- SMB logins are stored in the app's private storage, which other apps can't read. They're stored in plain text, though, so use a read-only account for the share if you can.
- Upload and download file names are cleaned up, and every write stays inside the TV's library folder.
- `minSdk` 21 (Android 5.0), `targetSdk` 35. The app declares the Leanback launcher but doesn't require it, so it also installs on regular Android devices.

### Open-source libraries

| Library | Used for | License |
|---|---|---|
| [LibVLC for Android](https://code.videolan.org/videolan/vlc-android) | Video playback / decoding | LGPL-2.1+ |
| [smbj](https://github.com/hierynomus/smbj) | SMB 2/3 client | Apache-2.0 |
| [Bouncy Castle](https://www.bouncycastle.org/) (via smbj) | NTLM crypto for SMB logins | MIT |
| [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd) | Web page and stream servers | BSD-3-Clause |
| [ZXing](https://github.com/zxing/zxing) | QR code on the setup screen | Apache-2.0 |

LibVLC is LGPL. It's used unmodified, as the shared libraries published by VideoLAN, so it can be swapped for another build.
