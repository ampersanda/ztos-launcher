# ztOS Launcher

An Android home screen in the style of ztMETRO, the shell of [ztOS](https://github.com/Noxyntious/ztOS). Works on Android 10 and later.

> [!WARNING]
> **This launcher is experimental.** Parts of it may not work on your phone. You use it at your own risk.

Tested on an Android 16 emulator and on a Pixel 6.

![Start](docs/start.png)

## What works

- Start with small, medium and wide tiles
- Hold a tile to move, resize or unpin
- App list with letters and search
- Hold an app in the list to pin, uninstall, add a widget, open App info or use the app's shortcuts
- Tiles show how many notifications an app has and turn over to show the newest one
- The gallery's tile goes through your newest photos, as the Photos tile of Windows Phone 8 did
- Three hubs as on Windows Phone 8, in the app list and as tiles. Each has a last section with the apps for it
  - People: your contacts by letter and your favourites. Tap someone to call, text, email or find them on the map. The tile is made of their photos
  - Photos: all photos by month, albums and favourites. A photo opens in your gallery app. The tile goes through the newest ones
  - Music + Videos: plays the music on your phone, by album, artist or song, also while you use other apps. A video opens in your video app. The tile shows the song that is playing. With notifications on tiles turned on, the hub shows and controls what other apps play too
- The ztMETRO keyboard for every app: letters, figures and signs, 24 faces, the key shown again over your finger, the dot that moves the cursor, a key height of your choice, key sounds that you can turn off, a little more room for the letters that are likely to come next (English and Indonesian)
- Hold an app in the list for ztMETRO's menu; Start and the list give way when pulled past their ends
- Search with the number keys: 225 finds Calculator
- A button under search shows only the apps that have widgets, to add one
- Widgets as medium, wide or large tiles, with square corners or a corner size of your choice in the settings
- White icons for almost every app, made from the app's own icon when there is no white one
- Shortcuts that apps ask to place on the home screen, such as a website from Chrome, as tiles
- Tiles swing away when an app opens and swing back afterwards
- 20 accent colours, dark or light background, a photo behind the tiles and 2 to 4 tiles in a row
- Portrait and landscape
- Phones with a keypad, such as the CAT S22 Flip: an outline shows what is selected
- New versions from GitHub

## Keypad

![Selecting, moving and resizing tiles with the keys of a CAT S22 Flip](docs/keypad.gif)

| Key | On Start | In the app list |
| --- | --- | --- |
| Arrows | Select a tile. Right from the last tile in a row opens the app list | Up and down select an app. Left goes to search, with the button for apps with widgets under it, and then to Start, right shows the letters |
| OK | Open | Open |
| Hold OK | Move, resize or unpin the tile | Menu of the app |
| C (backspace) | Open the app list | Back to Start |
| 0 to 9 | Open the phone app with that number | Go to an app by its letter: 2 for a, again for b |
| * and # | Open the phone app | Search |

In a hub, left and right go from section to section, 0 to 9 go to a letter and C goes back.

While you edit a tile, the arrows move it, OK changes its size, C unpins it and Back finishes.

OK on a widget with several buttons goes in among them: the arrows select a button and OK presses it. Back or C goes back to the tiles. A widget with one button is pressed at once.

Search shows no keyboard on the screen when you open it with the keypad: 46 finds Gmail, and OK opens the first app found.

To type letters with the keypad in other apps, turn on a keyboard that can, such as [Traditional T9](https://github.com/sspanak/tt9) or the one your phone came with. When you choose the ztOS keyboard it stays until you press a number key. Then Traditional T9 or Kika takes over, or else the keyboard you used before. That first press types nothing.

Notifications on tiles need your permission in "Launcher settings". The launcher reads them on the phone only, keeps them in memory while they are showing and never sends them anywhere.

Photos on the gallery's tile need your permission in "Launcher settings" too. The launcher reads them on the phone only.

Each hub asks for your permission when you open it: contacts for People, photos for Photos, music and videos for Music + Videos. What they show is read on the phone only, never changed and never sent anywhere.

The keyboard is turned on in Android's settings, which "Launcher settings" opens for you. What you type goes to the app you type in and nowhere else. The keyboard only remembers the word you are typing, to guess its next letter, and never a password.

Once a day the launcher asks GitHub whether there is a new version. That is all it uses the internet for, and it sends nothing about you or your phone. GitHub sees your IP address, as any website does. You can turn this off in "Launcher settings", or tap "check for updates now" there yourself. The first time, Android asks you to allow the launcher to install apps. After that, Android 12 and later put new versions in while you use another app. Older versions of Android ask each time.

App shortcuts, and shortcuts that apps place on Start, appear once the launcher is your home app, because Android only gives them to the home app.

## What is missing

See the [open issues](https://github.com/ampersanda/ztos-launcher/issues).

## Build

Needs JDK 17 and the Android SDK.

    ./gradlew assembleDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

Then open "Launcher settings" and tap "use as home app".

For a release build, run `./gradlew assembleRelease`. The APK is signed when `~/.android/ztlauncher/signing.properties` has `storeFile` and `password` lines for a keystore with the alias `ztlauncher`.

For a new version, raise `versionCode` and `versionName` in `app/build.gradle` and publish a GitHub release with the tag `v` and the `versionName`, with the signed APK attached. Phones find it within a day.

`tests/run.sh` checks the tile layout, the icon shapes and the version numbers without a phone.

## Licence

GNU GPL version 3 or later, see `LICENSE`. The tile layout, colours, sizes, icon shapes and animation curves are ported from ztMETRO and ztapps (GPL 2 or later) to Java. The Selawik font is by Microsoft under the SIL Open Font License, see `LICENSE-Selawik.txt`.
