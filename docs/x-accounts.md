# Accounts on X that the server reads

Chosen on 27 December 2026 after looking at 43 accounts and, for most, their last two to four weeks of posts. Every account is known by its number, which stays the same when the name changes.

| Account | Who | Shown as | Read every |
|---|---|---|---|
| @GMSRailway | General Manager, Southern Railway. Always first, in every round | Official | 5 min |
| @DrmChennai, @drmmadurai, @DRMTPJ, @SalemDRM, @drm_tvc, @DRMPalghat | The six divisions | Official | 15 min |
| @cmrlofficial | Chennai Metro Rail, linked from its own website | Official | 15 min |
| @TNRailinfo | Tamil Nadu Railway Info. Not the railway | **Not confirmed** | 5 min |

## Why one unofficial account

In 15 days it told about seven real changes that none of the seven railway accounts had put in words, and it writes out train numbers that the railway often gives only inside a picture. Its posts about delays on the same day came about 15 minutes after the official one (middle value of six), so it adds to the railway's own accounts and does not replace them: it missed 20 of 37 official reschedulings. Nobody could find out who runs it, and it has changed its name three times.

So the app never takes its word for a fact:

- Every alert from it begins with "Not confirmed", names the account and advises to check.
- It never changes what the app says about a train, and never overrules the railway.
- It never makes a sound at night.
- When the railway or a data service says the same, the alert is told once more, now as confirmed.
- Only posts whose first line is about a change of trains count, and only when they name a train and a place of our region. On its real posts of three weeks this kept 63 of 207; the rest were about tenders, plans, crime and history.

## Turned down

- **Other railway zones and divisions next to ours** (South Western, South Central, South Coast, Konkan): little about our region, and mostly pictures without words.
- **RailwaySeva and IRCTC's own account**: answers to complaints.
- **Newspapers and city accounts**: few posts about trains, and no train numbers.
- **An account named for the operations desk of the Palakkad division**: probably real, but nothing proves it, and its news is on @GMSRailway as well.
- **Fan and passenger accounts in Tamil Nadu and Kerala**: silent for months, or mostly opinions and pictures.

A new account is one line in `server/src/sources/xposts.js`, with `label: 'unconfirmed'` unless a railway website or the railway's own accounts prove whose it is.
