# Every feature, and how it was checked

"Rules" are the tests of the app's reasoning (`core/src/test`). They run on the computer and again on an Android phone, because Android reads text patterns with another engine. "Phone" are the tests that use the app on GitHub's Android phone the way a person does. "Live" says whether the real server gave a real answer on 27 December 2026.

## Finding trains and stations

| Feature | Checked by | Live |
|---|---|---|
| Train by number, name or a misspelt name | `aTrainIsFoundByItsNumberAndItsName` (phone) | Yes. A train the phone does not know is asked for |
| Train by route, class or time | `trainsAreFilteredByTimeAndClass`, `stationsAndPairsAreFound` (phone) | Yes |
| Trains between two stations | `stationsAndPairsAreFound`, `aWrongDateIsNotCalledNoConnection` (phone) | Yes |
| Full timetable, halts, running days, distance, also offline | `aTrainIsFoundByItsNumberAndItsName`, `offlineForHoursThenBack` (phone), `TimetableTest` (rules) | Yes. Offline once a train was opened |
| Station board | `thePlatformSaysHowSureItIs` (phone) | Yes |
| Chennai local trains | `localTrainsAndTheMetro` (phone) | Yes, all four lines. Needs internet |
| Chennai Metro | `localTrainsAndTheMetro` (phone) | Lines and stations only. Its times may not be copied, so the app opens the official page |
| Stations nearby and directions | `stationsNearby`, `farFromEveryStation` (phone) | On the phone itself |

## On the way

| Feature | Checked by | Live |
|---|---|---|
| Where the train is, delay, expected times | `staleOldAndTimetableOnlyAreNeverCurrent`, `sourcesThatDisagreeShowBoth` (phone), `StatusTest` (rules) | Yes, from third-party services |
| Platform and coach side by side, on Home, on the ticket, in the list of tickets and on the platform page | `thePlatformStandsBesideTheCoach` (phone) | Yes. Each says whether it is announced, expected or usual |
| Platform and its changes | `thePlatformSaysHowSureItIs`, `aLateChangeOfPlatformIsTold` (phone), `PlatformsTest` (rules) | Yes. "Expected" until the station's board announces it |
| Following the train without internet: GPS, phone masts, timetable | `gpsGuidesAndRingsAtTheDistance`, `mastsTakeOverInATunnelAndTheTimetableAfterThat` (phone), `JourneyTest` (rules) | Not on a real ride |
| Alarm before your stop | `TripTest`, all of it, and the restart run with and without a PIN (phone) | Not on a real ride |
| Speedometer | `gpsGuidesAndRingsAtTheDistance` (phone) | Not on a real ride |
| Sharing where you are | `seatsFaresAndSharing` (phone) | On the phone itself |
| Coach position and coach layout | `theCoachOrderSaysHowSureItIs`, `theOrderTurnsWhereTheTrainTurns` (phone), `CoachTest` (rules) | Yes. "Expected", from a third party |

## Before a journey

| Feature | Checked by | Live |
|---|---|---|
| Reminders two days, one day and hours before | `theDaysBefore`, `timeToLeave` (phone), `AheadTest` (rules) | On the phone itself |
| The right station, and a warning at the wrong one | `atTheWrongStationAndThenAtTheRightOne` (phone) | On the phone itself |
| When to leave, by road, local train or metro | `theWayToTheRightStation` (phone) | An estimate until live traffic is set up |
| Live traffic | `liveTrafficOnlyAfterAYes` (phone), `way.test.js` (server) | Waits for the owner's TomTom key |
| Weather, packing, alarm for early trains, calendar, message to the family | `theWayToTheRightStation`, `anEarlyTrain` (phone) | Weather: yes |

## Tickets and seats

| Feature | Checked by | Live |
|---|---|---|
| PNR status | `aPnrIsFoundHoweverItIsTyped`, `pnrCheckUpdatesAndFailsPolitely`, `lokoIsAskedFirstAndNamed` (phone) | irctc.dev answers and refuses a made-up number. Loko has not been tried live: it turns away GitHub's test phones. Never tried with a real PNR |
| Seats and fares | `seatsFaresAndSharing` (phone) | Yes |
| Tickets found in the messages already on the phone | `messagesFromBeforeTheAppWasHere`, `aMessageThePhoneKeptBack` (phone) | On the phone itself, with made-up messages in the railway's own wording |
| Bookings from an IRCTC account: sign in there, then "Add to Railcomet", paste or PDF | `theWayFromAnIrctcAccount`, `addToRailcometFromAnyApp` (phone), `TicketsTest` (rules) | On the phone itself, with made-up lists. The real page can only be seen by signing in, so its layout is not proven |
| Tickets by SMS, mail text, PDF, pasting or typing | `aRealBookingSmsBecomesATicketByItself`, `pastingWhatWasCopied`, `sharedMessageBecomesATicketOnce`, `ticketPdfIsReadAndKeptEncrypted`, `pastesWithSeveralTicketsAndTraps` (phone), `TicketsTest`, `BookingsTest` (rules) | On the phone itself |
| Your exact berth and every booking status | `everyBerthIsShownInItsPlace` (phone), `CoachTest` (rules) | On the phone itself |
| Tickets offline, behind fingerprint, face or PIN | `phonePinOpensTicketsWhenThereIsNoFingerprint`, `databaseAndSettingsAreNotReadable` (phone) | On the phone itself |
| Documents and DigiLocker | `documentsAreKeptAndLocked` (phone) | Opens DigiLocker's own page |
| Rail Madad, 139 and emergency numbers | `helpIsOneTapAway` (phone) | Opens the dialler and the official page |

## Alerts

| Feature | Checked by | Live |
|---|---|---|
| Cancelled, late, rescheduled, diverted, special, blocked | `EdgeTest`, `OddTest` (phone), `NoticeParserTest`, `AlertsTest` (rules), `events.test.js` (server) | Yes. Cancellation lists every 15 minutes, nine X accounts read around the clock |
| New special trains with a sound, a picture and the locked screen of their own | `AnnounceTest`, `closed-test.sh`: app closed, phone asleep and locked with a PIN (phone), `SpecialTest` (rules) | On the phone itself. **More**, **Settings**, **Show me how it looks** plays it on your own phone |
| Told again until you look, quiet at night, a call before booking opens | `itComesAgainAndThenBookingOpens`, `theNightIsQuietAndTheMorningIsNot` (phone) | On the phone itself |
| Watch a train, station or route, with days and hours | `aWatchHasItsOwnDaysTimesAndLimit` (phone) | On the phone itself |
| Delay limit, quiet hours, mute | `quietHoursHoldBackLatenessOnly`, `muteActionStopsOneTrain`, `languageAndQuietHoursAreOneTap` (phone) | On the phone itself |
| Source and age on every alert | `sameNoticeTwiceIsOneAlertWithSourceAndTime` (phone) | Yes |
| Today, history, state of the sources | `pastAlertsStayInTheHistory`, `everyKindOfFailureIsExplained` (phone) | Yes |
| Push messages that wake the phone | `push.test.js` (server) | Google accepts them. Arrival on a real phone: **More**, **Will alerts reach me?**, **Send a test alert** |

## The rest

| Feature | Checked by |
|---|---|
| Connects by itself, no account | `connectsByItselfAndRenewsItsPass` (phone) |
| Every permission from one button, and every refusal explained | `oneButtonAsksForEverything`, `refusalsAreExplained` (phone) |
| English, Tamil, letters up to 200%, day and night, every page | `LookTest`: names for TalkBack, size of every button, words that do not fit (phone) |
| Widget | `widgetShowsTheNextTrain` (phone) |
| Backup | `backupBringsEverythingBack` (phone) |
| The server is watched: by GitHub, by every phone and by itself | `aSilentServerIsSaidAndItsReturnToo` (phone), `up.test.js` (server), and a pretended outage on GitHub |

What no test phone can prove is listed at the end of [Edge cases and tests](edge-cases.md).
