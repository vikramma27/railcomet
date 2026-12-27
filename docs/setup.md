# Setting up Railcomet

About ten minutes. You need your phone and, once, the PC that holds the `setup` folder.

## 1. Install the app

1. On the phone, open <https://github.com/vikramma27/railcomet/releases/latest>.
2. Tap **railcomet-1.0.N.apk**.
3. When the phone asks, allow your browser to install apps, go back, and tap **Install**.
4. If Play Protect says it does not know the app, choose **More details**, then **Install anyway**. It says this for every app that is not from the Play Store.
5. If Play Protect blocks the app because it can read SMS or notifications, install it with a USB cable instead. On the PC, run:

   ```powershell
   powershell -ExecutionPolicy Bypass -File "setup\install-phone.ps1"
   ```

   It downloads the newest version, checks it, and says what to switch on. Google's page names downloads from browsers, chat apps and file managers as what it blocks; it does not mention cable installs.

If you had installed the separate add-on of an earlier version, uninstall it. The app does its work now.

Later versions install over the old one the same way. Your tickets and settings stay.

## 2. Connect it to your server

1. On the PC, open PowerShell in the folder that holds `setup` and run:

   ```powershell
   powershell -ExecutionPolicy Bypass -File "setup\pair-phone.ps1"
   ```

2. On the phone, open Railcomet, then **More**, **Your server**, **Scan the code**. Point it at the square on the PC.
3. The phone says **Connected**. Close the window on the PC.
4. Tap **Send a test alert**. A notification should arrive within a few seconds.
5. The timetable you keep on the server, if any, comes to the phone by itself.

Do this on each phone. Up to five phones can be connected.

## 3. Let alerts and alarms through

Open **More**, **Will alerts reach me?** It lists everything that could stop an alert and opens the right setting when you tap it. These are the ones that matter most:

| Phone | Setting |
|---|---|
| Samsung | Settings, Apps, Railcomet, Battery: **Unrestricted**. Also Settings, Battery, Background usage limits: add Railcomet to **Never auto sleeping apps** |
| Oppo | Settings, Apps, Railcomet, Battery usage: allow **background activity** and **auto launch**. In the list of recent apps, lock Railcomet |
| Poco | Settings, Apps, Railcomet: turn on **Autostart** and set Battery saver to **No restrictions**. In the list of recent apps, lock Railcomet |

Menu names can differ a little between software versions.

## 4. Optional: booking SMS and railway posts

The server already reads the posts of Southern Railway, its divisions, the Chennai Metro and one unofficial account on X. You need no X account and no X app for that.

The phone can pick up two more things by itself: tickets from booking SMS, and posts by Southern Railway that the X app shows, as a second way for when the server cannot reach them. Both are off until you allow them, and everything else works without them.

1. Open **More**, **Booking SMS and posts**.
2. Tap **Allow SMS**, then **Allow notifications to be read**.
3. If Android says the setting is restricted, let it refuse once. Then tap **Open App info**, the three dots at the top right, **Allow restricted settings**, and try again.
4. Only if you want the second way for posts: install the X app, follow **@GMSRailway** and switch on its bell for all posts.

An SMS that arrives after a restart, before you unlock the phone for the first time, is missed. Share it to Railcomet instead.

## 5. Before a journey

1. Open the train and tap **Wake me**. Choose your stop, the distance and the minutes.
2. Tap **Try the alarm sound** once.
3. On the train, tap **I'm on the train, follow it**.

The alarm rings at whichever comes first. Without GPS it uses phone masts, and without those it uses the timetable and rings early. It cannot ring if the phone is switched off. If the phone restarts on the way, unlock it once so that Railcomet can put the alarm back.

### Phone masts, for places without GPS

Railcomet learns where the masts are while GPS works, so its first trip on a line has none to go by and falls back to the timetable. To have them from the start:

1. Make a free account at <https://opencellid.org> and download the files for India (country codes 404 and 405).
2. Copy them to the phone, then open **More**, **Settings and language**, **Import an OpenCelliD file**. Railcomet keeps only the masts near railway lines.

## 6. Make a backup

**More**, **Backup file**. Choose a password and save the file somewhere that is not this phone. Nobody can open it without the password, including you.
