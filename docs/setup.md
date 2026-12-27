# Setting up Railcomet

About ten minutes. You need your phone and, once, the PC that holds the `setup` folder.

## 1. Install the app

1. On the phone, open <https://github.com/vikramma27/railcomet/releases/latest>.
2. Tap **railcomet-1.0.N.apk** (the one without "addon" in its name).
3. When the phone asks, allow your browser to install apps, go back, and tap **Install**.
4. If Play Protect says it does not know the app, choose **More details**, then **Install anyway**. It says this for every app that is not from the Play Store.

Later versions install over the old one the same way. Your tickets and settings stay.

## 2. Connect it to your server

1. On the PC, open PowerShell in the folder that holds `setup` and run:

   ```powershell
   powershell -ExecutionPolicy Bypass -File "setup\pair-phone.ps1"
   ```

2. On the phone, open Railcomet, then **More**, **Your server**, **Scan the code**. Point it at the square on the PC.
3. The phone says **Connected**. Close the window on the PC.
4. Tap **Send a test alert**. A notification should arrive within a few seconds.

Do this on each phone. Up to five phones can be connected.

## 3. Let alerts and alarms through

Open **More**, **Will alerts reach me?** It lists everything that could stop an alert and opens the right setting when you tap it. These are the ones that matter most:

| Phone | Setting |
|---|---|
| Samsung | Settings, Apps, Railcomet, Battery: **Unrestricted**. Also Settings, Battery, Background usage limits: add Railcomet to **Never auto sleeping apps** |
| Oppo | Settings, Apps, Railcomet, Battery usage: allow **background activity** and **auto launch**. In the list of recent apps, lock Railcomet |
| Poco | Settings, Apps, Railcomet: turn on **Autostart** and set Battery saver to **No restrictions**. In the list of recent apps, lock Railcomet |

Menu names can differ a little between software versions.

## 4. Optional: the add-on

It adds two things: tickets from booking SMS, and alerts from posts by Southern Railway's General Manager on X. It is a separate app because Android often blocks a downloaded app that asks to read SMS.

1. Install **railcomet-addon-1.0.N.apk** from the same release page, after Railcomet itself.
2. Open it and tap **Allow** on each card.
3. If Android greys the choice out, tap **Open App info**, then the three dots at the top right, then **Allow restricted settings**, and try again.
4. For the posts: install the X app, follow **@GMSRailway** and switch on its bell for all posts.

If Play Protect blocks the add-on, leave it out. Sharing a ticket message to Railcomet does the same job.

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
