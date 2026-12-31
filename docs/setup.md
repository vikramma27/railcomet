# Installing Railcomet

Install it, open it, tap **Allow all and start**. There is nothing else to set up: no account, no code, no server, no download of maps or masts.

## 1. Install

1. On the phone, open <https://vikramma27.github.io/railcomet/> and tap **Get the app**.
2. When the phone asks, allow your browser to install apps, go back, and tap **Install**.
3. If Play Protect says it does not know the app, choose **More details**, then **Install anyway**. It says this for every app that is not from the Play Store.

From version 1.0.10 on, the app updates itself: **More**, **Updates**. It looks on GitHub a few times a day, fetches a new version on Wi-Fi and installs it while you are not using the app. Each part can be switched off. Android asks once whether Railcomet may install apps; it installs only itself. Up to Android 11 the phone asks for one tap each time. Versions up to 1.0.9 cannot do this, so install 1.0.10 by hand once, over the old one. Your tickets and settings stay.

If you ever uninstall it, tick **Keep app data** when Android asks (Android 10 or newer), or save a backup first: **More**, **Backup**. If you had installed the separate add-on of an early version, uninstall it.

## 2. Open

1. The first page says **Connected. Nothing to set up.** Without internet it says that it connects by itself later, and it does.
2. Tap **Allow all and start**. The phone asks for one permission after the other, and the page says what each is for.
3. Refuse what you do not want. Everything else still works, and **More** has a page where you can change your mind.

| It asks for | Because |
|---|---|
| Notifications | Alerts about your trains |
| Precise location | The alarm before your station, stations near you, and when to leave. Your position stays on the phone unless you switch on live traffic |
| Location all the time (optional) | "Leave now" and "This is the wrong station" while the app is closed |
| Booking messages | Turns the railway's SMS into tickets, those already on the phone and new ones. Codes are never read, and nothing else is kept |
| Work while the phone sleeps, exact alarms, alarm over the lock screen | Alerts and the alarm come on time |
| Keep these permissions, start by itself | Some phones switch apps off that were not opened for a while |
| Railway posts in the X app (optional) | A second way to hear of changes. The server reads the railway's posts anyway |

If Android says a setting is **restricted**, let it refuse once. Then tap **Open App info**, the three dots at the top right, **Allow restricted settings**, and try again. The app shows these steps when it happens.

## 3. Phones that close apps

Open **More**, **Will alerts reach me?** It lists everything that could stop an alert and opens the right setting when you tap it.

| Phone | Setting |
|---|---|
| Samsung | Battery: **Unrestricted**. Also Settings, Battery, Background usage limits: add Railcomet to **Never auto sleeping apps** |
| Oppo, OnePlus, Realme | Battery usage: allow **background activity** and **auto launch**. In the list of recent apps, lock Railcomet |
| Poco, Xiaomi, Redmi | Turn on **Autostart** and set Battery saver to **No restrictions**. In the list of recent apps, lock Railcomet |

Menu names can differ a little between software versions.

Then listen to a new special train once, so that you know it when it comes: **More**, **Settings**, **New special trains**, **Show me how it looks**, and lock the phone at once. After eight seconds the screen lights up with a train, a horn and bells. Special trains on your own routes come like that, even with the app closed. They stay silent in your quiet hours and ring when those end.

## 4. Before a journey

Tickets come in by themselves from the railway's booking SMS, whichever app you booked in. Other ways are on the Tickets page:

- **From your IRCTC account.** Sign in in your own browser or in the IRCTC app and open My Account, My Transactions, Booked Ticket History. Hold a finger on the text, choose Select all, then "Add to Railcomet". Railcomet never asks for your password and never signs in for you: IRCTC forbids programs that use its site by themselves.
- **From any message, mail or web page.** Select the words and tap "Add to Railcomet", share them, or copy them and tap "Paste a message".
- **From a PDF.** Open it in Railcomet or share it. One PDF may hold several tickets.
- **By hand.** With the PNR alone, a button fills in the rest.

Once a ticket is there, the app thinks ahead:

- It reminds you two days before and on the evening before, and names the right station.
- On the day it says when to leave, from where you are, and moves that time when the traffic, the weather or the train changes.
- It tells you if you are standing at the wrong station, and where your coach stops once you are at the right one.
- **More**, **Settings**, **Before a journey** has the switches. Live traffic and looking up the PNR after the chart are off until you allow them.

To be woken before your stop:

1. Open the train and tap **Wake me**. Choose your stop, the distance and the minutes.
2. Tap **Try the alarm sound** once.
3. On the train, tap **I'm on the train, follow it**.

The alarm rings at whichever comes first. Without GPS it uses the phone masts that came with the app, and without those it uses the timetable and rings early. If the ride is late, the alarm moves with it. If it rings with time to spare, **Ring again in … minutes** puts it off.

It cannot ring if the phone is switched off. If the phone restarts on the way it still rings by the timetable, even before you type your PIN. Unlock it once so that Railcomet can follow the train again. **Total silence** in Do Not Disturb also silences alarms; the app warns you about that beforehand.

An SMS that arrives after a restart, before you unlock the phone for the first time, is picked up a little later, when the app next looks.

## 5. Make a backup

**More**, **Backup file**. Choose a password and save the file somewhere that is not this phone. Nobody can open it without the password, including you.

## If the download is blocked

Play Protect may refuse apps that can read SMS when they come from a browser. Google's page names downloads from browsers, chat apps and file managers as what it blocks; it does not mention installing by USB cable. Whoever runs the project has a script for that.
