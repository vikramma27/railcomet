# Edge cases and the tests that cover them

Every situation in the product document has a designed state and a test. Tests ending in *(phone)* run on GitHub's Android phone, *(rules)* on the shared rules in `core`, *(app rules)* on the app's own rules without a phone, and *(server)* on the server. All of them run on every change, and an installer is only published when all pass.

## Alerts and sources

| Situation | What Railcomet does | Test |
| --- | --- | --- |
| Source down, blocked or limited | Waits longer after each failure, says so in plain words | `everyKindOfFailureIsExplained` (phone), `breaker: three failures…`, `Retry-After is obeyed` (server) |
| Source changes its format | Refuses the answer and reports it in source health | `junk is dropped…`, `a list with too many broken rows…`, `health notices silence` (server) |
| Free checks used up | Checks only the most important watches and says so | `usedUpAllowanceSaysSo` (phone), `the month runs out in plain words…` (server) |
| Sources disagree | The official one wins and the conflict is shown | `sourcesThatDisagreeShowBoth` (phone), `officialWinsAndTheConflictShows` (rules) |
| Cancellation reversed, or a time revised again | Updates the same notification | `cancellationReversedUpdatesTheSameNotification`, `revisedTimeUpdatesTheSameNotification` (phone) |
| Same notice twice | One alert | `sameNoticeTwiceIsOneAlertWithSourceAndTime` (phone), `sameNoticeSameId` (rules) |
| Overnight train | Followed by the day it leaves its first station | `overnightTrainUsesTheDayAtTheWatchedStation`, `overnightRunBelongsToItsStartingDay` (rules) |
| Weekly, special or renumbered train | Running days and valid dates are kept | `weeklyAndEffectiveDates`, `twoVersionsOfANumber` (rules) |
| Holiday or temporary timetable | Used only on its own dates | `holidayTimetableOnlyOnItsDates` (rules) |
| Delay recovers or grows | A new alert only when it really changes | `delayAlertsOnlyOnARealChange` (rules) |
| Cut short or diverted past your station | Names the stop that is lost | `partCancelledPastMyStationSaysWhatIsLost` (phone), `cutTrainNamesTheStopItReallyMisses`, `divertedPastTheWatchedStation` (rules) |
| Unclear date or text | Shows the original words and does not guess | `aNoticeNobodyCanReadKeepsItsWords` (phone), `impossibleDateIsNotRead`, `openEndedDateIsNotRead`, `noDateNoAlert` (rules) |
| Tamil, Hindi, picture or scanned notice | Keeps the original with its link, marked as not read | `tamilAndHindiStayAsTheyAre`, `aScanWithNoText` (rules) |
| Cyclone with many cancellations | One summary instead of a flood | `cycloneMakesOneSummary` (phone), `a flood is taken in parts…` (server) |
| Phone offline for hours | Fetches what is true now and drops what is over | `offlineForHoursThenBack` (phone) |
| The first questions fail when the connection returns | Asks again after 3, 10, 30, 60 and 120 seconds | `offlineForHoursThenBack` (phone) |
| Android stops the app in the middle of reading notices | Notices count as read only after their alerts are out, so they come again | `stoppedHalfwayNothingIsLost`, `aPostSurvivesTheAppBeingStopped` (phone) |
| A notice arrives but the train's stops cannot be asked for | The notice is kept and tried again for three days | `aNoticeWaitsForItsTrainWhenTheLineDrops` (phone) |
| Railway post on X | The server reads it within 5 minutes for Southern Railway and 15 for a division or the metro, and the phone turns it into an alert about your train | `aPostReadByTheServerBecomesAnAlert` (phone), `a railway post becomes a notice…` (server) |
| News from an account that is not the railway's own | Marked "Not confirmed" everywhere, never changes what the app says about a train, stays silent at night, and becomes a new alert once the railway says the same | `aRumourIsCalledOneUntilTheRailwaySaysIt`, `aRumourNeverOverrulesTheRailway` (rules), `an account that is not the railway's own is always marked…` (server) |
| Post in Tamil, or one the app cannot read for certain, that names your train | An alert with the post's own words and no claim by the app | `aPostThatNamesYourTrainReachesYouInItsOwnWords`, `aTrainNamedInAPostIsNotedWithoutAClaim` (rules) |
| "12635/36" for a pair of trains | Both trains, and never a date | `trainNumbersAmongOtherNumbers` (rules) |
| The same special train told with and without its days | One alert, which takes over the days | `aSpecialTrainWithAndWithoutItsDays` (rules) |
| The post service fails | Asked once more at once, then X's own page, then less often, never longer than 15 minutes apart. Posts from that time still come | `one failed answer…`, `trouble of any kind…`, `FxTwitter fails…` (server) |
| Many posts at once, or days without the server | Older pages are read back to the last known post, up to seven days | `many new posts…`, `after days without the server…` (server) |
| An account is renamed, copied or shares another's post | Known by X's number, so it is followed, ignored or told once | `a renamed account…`, `only the chosen accounts…`, `a post shared by a division…` (server) |
| A post that was cut short | The whole text is fetched. If that fails, it is shown as cut and a missing day is not guessed | `X's page cuts long posts…` (server), `aPostThatWasCutShortIsNotGuessedAt` (rules) |
| A train leaves after midnight | It stays the train of the day it was due, and the new day is written out | `leavingAfterMidnightStaysTheSameDaysTrain` (rules) |
| Three offices announce the same special train | One alert, with the railway's own words on top | `aSpecialTrainToldByThreeOfficesIsOneAlert` (rules) |
| The X app shows a railway post | Read too, only from Southern Railway, once, and only if allowed. A post that was already on the screen counts | `aRailwayPostOnTheScreenBecomesAnAlert` (phone), `onlyTheRailwaysPosts` (app rules) |
| The app is not opened for months | Warns that Android may take its permissions away, and opens the setting | the page "Will alerts reach me?" in every look test (phone) |
| Late message | Shows when it happened and marks it as old | `lateNewsIsMarkedOldAndPastDaysStaySilent` (phone) |
| Nothing heard | Never shown as "on time" | `silenceIsNeverOnTime` (rules), `longSilenceFromTheServerShows` (phone) |
| Notifications refused or a channel muted | A clear warning in the app | `refusalsAreExplained`, `channelsSayWhenTheyAreOff` (phone) |
| Battery saver, or app closed by the phone | Steps for Samsung, Oppo and Poco, and a test alert | `pageStateSurvivesTheSystemClosingTheScreen`, `ringsInDeepSleepAndLightsTheScreen` (phone) |
| News arrives while the app is open | It slides in inside the app with the same sound and vibration, and the notification waits quietly in the shade instead of covering the screen | `newsWhileTheAppIsOpenShowsInside` (phone) |
| Bad news about your own train | It stands on top of your own train's card, before all other alerts, and is never folded into a group | `i_states` (phone) |
| Restart or app update | Watches, tickets, checks and alarms are put back, and a journey that was being followed asks to go on | `everythingIsBack` after a real restart, with the question looked for on the screen (phone) |
| Server off, or a new message address | Shows the last contact and registers the new address | `longSilenceFromTheServerShows` (phone), `phones: register, refresh…` (server) |
| Wrong clock or another time zone | Uses the server's time and Indian time everywhere | `wrongClockUsesTheServersTime` (phone), `indianTimeAnywhere` (rules) |
| Large letters, screen reader, dark mode | Nothing is cut, every button has a name and is big enough, status always has a word | `b_day`, `c_night`, `d_tamil`, `e_largeLetters`, `f_largeTamil`, `i_states` on every page (phone) |
| A ticket whose train you never put on a list | The trains on your tickets and of your alarms are watched by themselves, for the day you travel and no other. A notice that came before the ticket still counts | `theTrainOfATicketIsWatchedByItself` (phone) |
| A cyclone names more trains than can be asked about at once | The rest are asked about in the next rounds. None is lost and none is asked for twice | `aHeapOfUnknownTrainsLosesNone` (phone) |
| No service knows a train number, for example after it was renumbered | Says so, suggests a search by stations, and does not use up the free allowance by asking all day | `aNumberNobodyKnowsIsSaidAndNotAskedForAllDay` (phone), `a train number no source knows…` (server) |
| A rumour says a train stops short | Marked "Not confirmed". No stop is struck out and no alarm page warns | `aRumourStrikesNoStopOut` (phone) |
| Several trains run again after separate alerts | One notification says so, and the old ones go | `goodNewsClearsTheOldOnes` (phone) |
| A cancelled train runs again on one of its days | The other days stay cancelled, on the lock screen too | `oneDayComesBackAndTheOtherStaysCancelled` (phone), `AlertsTest` (rules) |
| An old link to an alert that was removed | Says so instead of an empty page | `aLinkToAnAlertThatIsGoneSaysSo` (phone) |
| The kind "Late trains" or "News" is muted in Android | Said under "Will alerts reach me?", less urgently than a muted alarm | `aMutedKindOfAlertIsSaid` (phone) |
| The phone's date is wrong, so no safe connection is possible | Says that the date is wrong, not that there is no internet | `aWrongDateIsNotCalledNoConnection` (phone) |
| The free server has reached its daily limit or is full | Says that it is a limit and when it goes on. Saved tickets, alarms and timetables work as always | `theServersOwnLimitIsSaidAsOne` (phone), `installs` tests (server) |
| The phone's storage is full | Says so when something of yours cannot be saved. What the app only keeps for later is left out, and the alarm rings all the same | `aFullPhoneStillRingsAndSaysWhy` (phone) |

### New special trains while the app is closed

| What can happen | What Railcomet does | Checked by |
|---|---|---|
| The app is closed, the phone asleep and locked | The message wakes the phone. For your own routes the whole locked screen shows the train, without anything private on it | `closed-test.sh` (phone) |
| You are using another app | A moving card at the top, and nobody is taken out of the other app | `itLooksLikeNothingElse`, `closed-test.sh` (phone) |
| It is night | It waits silently in the list and rings when the quiet hours end, even if the app was closed in between | `theNightIsQuietAndTheMorningIsNot`, `closed-test.sh` (phone) |
| You did not notice it | Told again after half an hour and after three hours for your own routes, once more after three hours for others. A rumour about another route is told once | `itSpeaksUpAgainUntilSomebodyLooks` (rules) |
| You opened it or put it away | It stops. Only the call before booking opens is left | `puttingItAwayIsAnAnswer` (phone) |
| The notice says when booking opens | A call ten minutes before, with a running clock. By itself for your own routes, with one tap for others | `itComesAgainAndThenBookingOpens`, `anotherWayIsOneTapToBeReminded` (phone), `whenBookingOpens` (rules) |
| It gives only the day, two days, or no clear day | A call at 7:30 that morning, or none. Nothing is guessed | `whenBookingOpens`, `bookingIsRemembered` (rules) |
| It leaves from Tambaram and you watch Chennai Egmore | It counts as your route, because both are stations of Chennai | `aSpecialFromAnotherStationOfTheCityIsOnMyWay` (rules) |
| Only an account that is not the railway's own says it | "Not confirmed yet", and no full screen. When the railway says the same, you are told again in full | `aRumourSaysThatItIsOne` (phone) |
| A train and its return, or many trains in one post | One card | `oneCardForATrainAndItsReturn` (rules), `manyAtOnceAreOneCard` (phone) |
| The notice does not name two places for certain | The notice's own words instead of a route | `theCardNeverInventsPlaces` (rules) |
| Notifications are switched off, or turned down | The page "Will alerts reach me?" says so, and what was missed is told as soon as they are on | `refusedNotificationsAreMadeUpFor`, `aMutedKindOfAlertIsSaid` (phone) |
| The phone wakes up before it has a connection | Asks again after a moment, and then as soon as there is one | `closed-test.sh` (phone) |
| The phone's maker stops apps in the background | The page "Will alerts reach me?" says for how many hours it did, and opens the right setting | `aPhoneThatStoppedTheAppIsNamed` (phone) |
| A second special train between the same two places | Another number, another day, or the same office a day later: told as a new train. The same train from another office is not told twice | `anotherTrainBetweenTheSamePlacesIsNews` |
| One train under a headline, without "has notified" | Its number, day and way are read | `aSingleTrainUnderAHeadlineKeepsItsNumber` |
| The phone is switched on at night after missing a reminder | It waits for the morning. Only a booking that opens at night rings | `switchedOnAtNightItWaitsForTheMorning`, `closed-test.sh` |
| It comes while the alarm before a station rings | It never covers the alarm page. The card waits in the list | `Specials.show` |
| The phone restarts before anybody has looked | The announcement is put back into the list, without a sound | `restart` part (phone) |

### When the server fails

| What can happen | What Railcomet does | Checked by |
|---|---|---|
| The server does not answer for half an hour | The phone says so once, says what to do meanwhile, and tells you when it is back | `aSilentServerIsSaidAndItsReturnToo` (phone) |
| The phone itself has no internet | Nothing is blamed on the server | `aPhoneWithoutInternetBlamesNobody` (phone) |
| The server answers but no longer looks for news, or cannot read the railway's posts | Noticed too, and named | `aServerThatStoppedLookingIsNoticed` (phone) |
| Cloudflare's timer stops | The next phone or watch that asks sets off what is due | `up.test.js` (server). Tried on the real server on 27 December 2026: 43 minutes after its last round, one visit had it reading the railway's posts again 14 seconds later |
| Some accounts do not answer while it catches up | Four are read side by side, and what has come within 14 seconds is kept. Cloudflare ends such work after 30 seconds, which the first trial on the real server ran into | `a source that never answers…`, `an answer that comes too late…` (server) |
| The reader of railway posts says "asked too often" | Its limit counts by the minute and by address, and Cloudflare's addresses are shared. The next round five minutes later asks again, the General Manager's account first | `"too often" is over with the minute…` (server) |
| GitHub's own timer starts nothing | Each check sets off the next one after ten minutes. A push to `main` starts the row again if it breaks | Watched on GitHub, 27 Dec 2026 |
| GitHub's watch does not run | The server notices after three hours, and the list of sources shows it | `up.test.js` (server) |

## Journey and alarm

| Situation | What Railcomet does | Test |
| --- | --- | --- |
| Weak GPS in a coach or tunnel | Uses phone masts, then the timetable, and shows which | `mastsTakeOverInATunnelAndTheTimetableAfterThat` (phone), `gpsFirstThenMastsThenTimetable` (rules) |
| Unknown mast, or no SIM | Ignores it and uses GPS or the timetable | `masts`, `nothingAtAllRingsEarlyOnTheTimetable` (rules) |
| Mast record that is far off or has moved | Refuses jumps that do not fit the line or the speed | `aFarMastIsRejected`, `mastsFarFromTheLineAreRejected` (rules), `farAwayFixesAreIgnoredAndTheWrongLineIsSaid` (phone) |
| GPS and masts both lost near your stop | Rings early on the timetable and says why | `lostSignalNearTheStopRingsEarly` (phone), `signalLostNearTheStopStillRings` (rules) |
| Another line, a diversion or the wrong train | Says that the position does not match | `wrongTrainIsNoticed`, `oneBadFixIsNotAWrongTrain` (rules) |
| Silent mode, Do Not Disturb, no data, another app open | Rings on the alarm channel, with a Stop button on top | `ringsFromTheTimetableWithSilentModeNoDataAndAnotherAppOpen` (phone) |
| Phone asleep and locked | Rings and lights the screen | `ringsInDeepSleepAndLightsTheScreen` (phone) |
| Low battery on the way | Warns once, unless it is charging | `aLowBatteryOnTheWayIsSaidOnce` (phone) |
| Late train | The alarm moves with it | `aLateTrainMovesTheAlarm` (phone) |
| The last known position is old because the phone slept | Only a position from the last minutes may hold the alarm back; otherwise it rings by the timetable | `anOldPositionDoesNotHoldTheAlarmBack` (phone) |
| No GPS in the coach and the screen is off | The app keeps the processor awake while it follows a train, and only then | `thePhoneStaysAwakeOnlyWhileFollowing` (phone) |
| Android stops the app on the way | The timetable alarm stays set, and a notification offers to go on | `aStoppedJourneyOffersToGoOn` (phone) |
| Many changes are saved within a moment | The lists on the screen only move forward, never back to an older state | `theListsNeverStepBack` (phone) |
| You choose another station or distance on the way | The journey follows the new choice at once and never brings the old one back | `anotherStationChosenOnTheWayIsUsedAtOnce` (phone) |
| You follow a train with the alarm off | Following ends by itself at your station, so the battery is spared | `followingEndsAtTheStationWithTheAlarmOff` (phone) |
| Following or the test sound is stopped at the very moment something starts | Nothing crashes, and an alarm that is about to ring still rings | `startingAndStoppingAtTheSameMomentIsSafe` (phone) |
| The phone is busy with messages for other apps when the alarm is due | The alarm message is marked urgent, so Android delivers it first | `theAlarmMessageIsUrgent` (phone) |
| The alarm is due while the encrypted storage is still opening after a restart | It rings after six seconds at the latest, and the station's name follows | `ringsEvenWhileTheStorageIsStillOpening` (phone) |
| A journey is ended the moment after it was saved | It goes, and so does its alarm | `aJourneyEndedAtOnceIsGoneWithItsAlarm` (phone) |
| Two journeys on the same train, a week apart | Each has its own alarm page, coach and notification. Ending one leaves the other alone | `twoJourneysOnOneTrainStayApart` (phone) |
| A night train is joined after midnight | The alarm page shows the date you really board | `theDayOfBoardingIsShownWhenANightTrainIsJoinedAfterMidnight` (phone) |
| It is not certain on which day a two-day train left its first station | The full timetable is asked for. Until it is certain, both days are looked out for | `theRunIsNeverGuessed` (phone) |
| The train's stop list does not name your station | No alarm is set that could never ring, and the page says why | `anAlarmThatCouldNeverRingIsRefused` (phone) |
| The train is cancelled or no longer reaches your station | The alarm page says so. Only you switch the alarm off | `theAlarmPageSaysWhenTheTrainDoesNotRunOrStopsShort` (phone) |
| The ticket is changed or cancelled after its alarm was set | A notification and the alarm page say so. Deleting a ticket asks about its alarm | `changesOfTheTicketReachTheAlarm`, `deletingATicketAsksAboutItsAlarm` (phone) |
| "Total silence" also silences alarms | Said before you need the alarm, with a button to the setting | `totalSilenceIsSaidBeforeTheAlarmIsNeeded` (phone) |
| The alarm rings with time to spare | "Ring again in … minutes", only when the station is not near and its distance is not certain | `anEarlyAlarmCanBePutOff` (phone) |
| The phone restarts at night and nobody types its PIN | The alarm still rings, fills the screen and stops with one button. Before the PIN the phone only knows a time and a number, nothing about the journey | a real restart with a PIN, `theJourneyKnowsThatItRang`, `theEarlyListNamesNothing` (phone) |
| The phone has no alarm sound | Tries the ringtone, then a tone that needs no file | `ringsEvenWhenThePhoneHasNoAlarmSound` (phone) |
| Coach order changed or reversed | Two services are asked. If they agree it says so and stays "expected"; if they hold it the other way round, or differ, the page says to check the coach board on the platform | `coach` (server), `theCoachOrderSaysHowSureItIs` (phone) |
| The train turns round on the way (Kollam) | After that station the order is shown the other way, engine in front again. A turn the track does not have, or at a station that is not on the way, is not believed | `PlatformsTest` (rules), `theOrderTurnsWhereTheTrainTurns` (phone, real map) |
| Your coach is missing from the list, or only one service lists it | The other service's list is shown and named; if nobody has it, the page says so | `yourCoachIsLookedForInBothLists` (rules), `theCoachOrderSaysHowSureItIs` (phone) |
| Only one of platform and coach is known | Both always stand side by side. What is not known yet says so, and each says whether it is announced, expected or usual | `thePlatformStandsBesideTheCoach` (phone) |
| A train without an engine, or coaches written S05 or S-5 | Counted from the front; every spelling is the same coach | `coachNames`, `theOrderAsPublished` (rules) |
| Platform announced, only expected, or only the usual one | Shown in these words, with the source and its age. What the station's board announces beats everything else | `whatTheStationAnnouncesCountsMost` (rules), `thePlatformSaysHowSureItIs` (phone) |
| Two sources name different platforms | The better one is shown, and the other beside it | the same two tests |
| Platform "0", "-" or empty | "Platform not known yet", never a number | `numbersAsServicesWriteThem` (rules), `platform` (server) |
| Platform announced while nobody looks | The phone wakes itself 120, 95, 75, 60, 45, 30, 20 and 10 minutes before boarding and asks the station, until the platform is announced; then at most three times more for a late change. Ten questions at most for a journey. The first announcement is a notification, with or without reminders switched on | `theStationIsAskedSeldomAndInTime` (rules), `theAnnouncedPlatformComesByItself` (phone), `the platform of a journey is asked only from services that say "announced"` (server) |
| The answer names your number but not your coach | No coach is marked on the platform, and a button leads to the ticket to add it | `aCoachNobodyNamedIsNotMarked` (phone) |
| Platform changed late | An alert with the new and the old number, also during quiet hours. A guess never takes an announcement back | `lateChangesAreTold` (rules), `aLateChangeOfPlatformIsTold` (phone) |
| The last hour before boarding | The station's board is asked by itself, at most every quarter of an hour | `beforeBoardingTheStationIsAskedByItself` (phone) |
| The same train of yesterday or tomorrow on the board | Its platform is not taken for yours | `anotherRunIsNotThisTrain` (rules) |
| A number typed as 451-2345678, "PNR: ..." or "12635 Vaigai Express" | Read as what it is; seven digits say how many are needed | `numbersInTheSearchBox` (rules), `aPnrIsFoundHoweverItIsTyped` (phone) |
| Only "Chennai" typed | Egmore and Central first, not the station with the shortest name; "Chennai to Madurai" offers both | `aCityMeansItsMainStation` (rules), `stationsAndPairsAreFound` (phone) |

## Tickets and documents

| Situation | What Railcomet does | Test |
| --- | --- | --- |
| Unreadable or old message | Opens a form to type it in | `unreadableMessageOpensTheForm` (phone), `unreadableGivesNothing` (rules) |
| Same ticket twice | Joined into one | `sharedMessageBecomesATicketOnce` (phone), `duplicatesMerge` (rules) |
| Cancelled or changed after import | Shows when it was imported, and never as the status now | `cancelledTicketIsShownAsCancelled` (phone) |
| SMS permission refused | Sharing and files still work, and a page says how to allow it later | `refusalsAreExplained`, `sharedMessageBecomesATicketOnce`, `ticketPdfIsReadAndKeptEncrypted` (phone) |
| Booking SMS arrives | Becomes a ticket by itself. A message with an OTP or a password is never read | `aRealBookingSmsBecomesATicketByItself` (phone), `bookingMessagesPass`, `everythingElseStays` (app rules) |
| A message about a ticket from somebody who is not the railway | A complete booking is added and marked as passed on. It never changes or cancels a ticket | `aRealBookingSmsBecomesATicketByItself` (phone), `lookalikesAreNotTheRailway`, `passedOnByAFriend` (app rules) |
| A fake "claim your refund" message | Nothing is read from it, and the app says why | `pastesWithSeveralTicketsAndTraps` (phone) |
| Booked before Railcomet was installed, or the phone kept a message back | The railway's messages of the last 130 days are looked through, in the order they came. Journeys that are over or cancelled are left out | `messagesFromBeforeTheAppWasHere`, `aMessageThePhoneKeptBack`, `aPhoneWithoutSuchMessages` (phone) |
| A ticket that was deleted, or changed by hand | Neither an old message nor a new chart brings it back or undoes the change. Only the button "Find them in my messages" does | `messagesFromBeforeTheAppWasHere` (phone) |
| The booking list of an IRCTC account, selected, copied or printed | Each booking becomes a ticket. Past and cancelled ones are left out. Where it is not clear which train or day belongs to which PNR, the field stays empty | `addToRailcometFromAnyApp`, `theWayFromAnIrctcAccount`, `severalTicketsInOnePdf` (phone), `aListWithTheTrainAboveItsPnr`, `aListWithTheTrainBelowItsPnr`, `nothingSlipsToTheNeighbour`, `aPrintedListIsNoSlip` (rules) |
| The day, the stations or the hour stand above the train in a copied list | The reader finds out from the whole list where a booking begins. If one booking lacks its date, or the copy begins in the middle, the dates stay empty and the app asks | `aLabelledDayAboveTheTrain`, `daysInFiguresAboveTheTrain`, `stationsAndTimesAboveTheTrain`, `nothingSlipsToTheNeighbour` (rules) |
| "Sleeper (SL)" or "Ladies (LD)" in a booking: both are also station codes, Surathkal and Londa | A class or a quota in brackets is a station only right behind that station's name | `aClassIsNoStation` (rules), `addToRailcometFromAnyApp` (phone) |
| A PNR answer says "CNF 42" and leaves the coach out | The berth is lit from its number and class; the coach comes from the ticket on the phone when the numbers agree, and never when they differ | `theNumberWithoutTheCoach` (rules), `aNumberWithoutItsCoachIsLit` (phone) |
| A post names no train, and everything stands in its picture | The phone reads the picture four times. Only what most readings agree on is shown, one alert for each train, and the picture is on the alert page | `PictureTest` (rules), `thePictureOfAPostIsRead`, `realPicturesAreRead` (phone) |
| The picture cannot be loaded or read yet | The general alert comes first; the details replace it later without a second sound for the same train | `thePictureComesLater` (phone) |
| A picture about trains that change | Nothing is claimed from it as a new special train. The alert names the numbers and shows the picture | `whatTheTextSaysWins` (rules) |
| The square code is small, turned, tilted, pale, forwarded or white on black | ZXing-C++ first, then a larger and sharper picture; ZXing where ZXing-C++ does not start. A code checks itself, so it is read exactly or not at all | `codesInBadPictures` (phone), `ClearTest` |
| The free requests of the day are gone when the train is about to leave | Three hours before boarding and on the way, a question may borrow from later days. A month that begins on another day than expected is noticed within six hours | `aJourneyAboutToStartIsNotPaced` (phone), `quota.test.js` |
| The free checks refill | The page shows the next refills as a countdown. One quiet notification a month, in the daytime, only when the server really counts anew | `aRefillIsToldOnce` (phone), `FreeTest` |
| How many free checks are left | One page adds up all services by kind, says when they start anew, and counts again every 30 seconds while it is open | `freeChecksAreCountedAnew` (phone), `the free checks are added up by kind` (server), `FreeTest` |
| Another Android has that switch elsewhere, or none | Whether the app is at risk is asked from Android, not from the page. "No such switch" puts the notice away until the next Android version. After 45 days without being opened, half of what Android waits, the app asks to be opened once | `withoutTheSwitchTheAppAsksToBeOpened` (phone) |
| Android's switch for unused apps is far down a long page | A short guide names the switch in the phone's own words, says that it stands at the end of the page, and opens that page. Android has no way to open it at the switch itself | `theSwitchForUnusedAppsIsShown` (phone) |
| The app's own looks reach their share of the hour | Nothing is announced; the next look comes later. The notice appears only when every free service is really used up | `usedUpAllowanceSaysSo` (phone), `installs.test.js` (server) |
| A friend forwards a booking for the train you are on too | It becomes a ticket of its own. What you typed in about your own journey stays as it was | `whoseTicketItIs` (rules), `aFriendsBookingIsAnotherTicket` (phone) |
| Words about a cancellation that somebody forwarded or pasted | Shown as the words the ticket came from. Only a message from a railway sender is called the railway's | `whoSaidIt` (rules) |
| You correct the train number of a ticket | The old train's name, times and chart go with it | `aCorrectedTrainNumber` (phone) |
| The app is opened again from the list of recent apps | What was shared the first time is not added again, and a deleted ticket does not come back | `nothingIsAddedTwiceFromTheRecentApps` (phone) |
| Two scans in a row that cannot be read | Each has its own form with its own paper. A form that is left takes its paper with it | `twoPapersThatCannotBeRead` (phone) |
| Saving a ticket from a message fails | The message does not count as read, so the next look finds it again | `aMessageIsReadAgainWhenItsTicketCouldNotBeSaved` (phone) |
| Pasting when nothing is copied, or something without a PNR | The app says so and keeps nothing | `pastingWhatWasCopied` (phone) |
| A whole ticket with a booking app's own link in it | It is added with a warning and the link is never opened. Such words never change a ticket that is already here | `aWholeTicketWithAStrangeLink` (phone) |
| Several tickets in one PDF, or several files at once | Every ticket is added with its own copy of the PDF. Files without a ticket go to Documents | `severalTicketsInOnePdf`, `severalFilesAtOnce` (phone) |
| A PDF locked with a password | The app says so and what to do. Nothing is kept | `aLockedPdfIsSaidToBeLocked` (phone) |
| Only the PNR is known | The form can fill in the rest from the PNR, after a tap | `theRestFromThePnr`, `aPnrTheServiceDoesNotKnow` (phone) |
| Several tickets in one message | All are added | `pastesWithSeveralTicketsAndTraps` (phone) |
| Confirmed, RAC, waiting, child without a berth and cancelled on one ticket | Each passenger has a status, and the ticket says how many have which | `everyBerthIsShownInItsPlace` (phone), `BookingsTest`, `TicketsTest` (rules) |
| A PNR check answers only "CNF", before or after the ticket itself was added | The berth from the ticket stays lit. Tickets that lost it in an older version get it back from their own saved PDF or picture | `thePaperLightsTheBerthUp` (phone), `thePaperNamesWhatTheCheckLeftOut`, `thePlaceComesBackFromTheOwnPaper` (rules) |
| "RAC 5" or "WL 38" looks like a seat number | It is a place in a queue and is never drawn as a seat | `everyBerthIsShownInItsPlace` (phone), `BookingsTest` (rules) |
| Two people with the same RAC berth | Shown as shared, which is right | `everyBerthIsShownInItsPlace` (phone) |
| Cancelled, but the message does not say for whom | The ticket asks, and keeps the seats until it is answered | `everyBerthIsShownInItsPlace` (phone) |
| A coach type whose numbers nobody has published, or that is built in several ways | No drawing, and the reason | `CoachTest` (rules), `everyBerthIsShownInItsPlace` (phone) |
| Moved to another class or coach when the chart is made | The new place counts, and the ticket says what was booked | `everyBerthIsShownInItsPlace` (phone), `TicketsTest` (rules) |
| Android says the setting is restricted | The page gives the steps and opens the right place | `theAutomaticPageSaysWhatIsOn`, `refusalsAreExplained` (phone) |
| No fingerprint, or it changed | The phone's PIN opens them | `phonePinOpensTicketsWhenThereIsNoFingerprint` (phone) |
| Lost or new phone | An encrypted backup file you keep | `backupBringsEverythingBack`, `damagedAndForeignFilesAreRefused` (phone) |
| Android's key store does not answer for a moment | Waits and asks again. Saved data is given up only when its key is gone for certain | `aBusyKeyStoreNeverCostsTheTickets` (phone) |
| The saved data file is damaged | It is put aside, the app starts again, and a notification and a card say so until you have read it | `aDamagedFileIsPutAsideAndTheAppStarts`, `lostDataIsSaidUntilItIsRead` (phone) |
| Private details | Encrypted, never logged, sent only when you ask for the status | `databaseAndSettingsAreNotReadable` (phone), `a PNR is never logged…` (server) |
| Official page not working | Offers 139 and copies the details | `pnrCheckUpdatesAndFailsPolitely` (phone) |
| You change or delete a ticket while its PNR is being checked | Your change stays, and a deleted ticket does not come back | `aLateAnswerNeverUndoesWhatYouDidToTheTicket` (phone) |
| A booking and its cancellation arrive in the same second | They are read one after the other and end as one cancelled ticket | `aBookingAndItsCancellationInTheSameSecond` (phone) |
| The railway's own message lacks a part | The ticket is kept and says what to fill in. A half message from anybody else is not | `aRailwayMessageWithAPartMissingIsKeptAndAPrivateOneIsNot` (phone) |
| An old backup is restored on a phone that knows more by now | Nothing newer is undone, and no journey starts to be followed by itself | `anOldBackupUndoesNothing` (phone) |

### Tickets that are pictures, and the copy in Drive

| Case | What happens | Test |
|---|---|---|
| A PDF without text, a photo, a turned or small picture | The square code is read first, then the print | `ticketsThatArePictures` (phone) |
| Seat, berth, coach and status in every mixture | Your own place lights up only when coach, number and plan agree; otherwise the app says what is missing | `InsideTest` (rules) |
| The printed berth word contradicts the number | Nothing is lit | `printedWordWinsAndAContradictionDrawsNothing` (rules) |
| A new phone finds an older copy | Nothing is saved over it until the owner chooses | `driveBringsEverythingBack` (phone) |
| Wrong or forgotten password, damaged copy, no copy | Said in words; nothing on the phone changes | `driveWithAPasswordOfYourOwn`, `driveInTrouble` (phone) |
| Two phones with one Google account | Each has its own copy; a third phone gets both | `driveWithTwoPhones` (phone) |
| No copy could be made for three days | Said on the backup page and in More | `driveWithTwoPhones` (phone) |
| No connection, Drive full, signed out, Google does not know the app | Said in words. The older copy and the time it was made stay | `driveInTrouble` (phone) |

## New versions of the app

`updating` in the table is a test in which an older version really updates itself on GitHub's Android phones, versions 10 and 14 (`.github/update-check.sh`).

| Situation | What Railcomet does | Test |
| --- | --- | --- |
| A new version is out | Says so once, fetches it on Wi-Fi and installs it over itself. Tickets, alarms and settings stay | `eachVersionIsAnnouncedOnce` (phone), `updating` |
| The app is open, an alarm rings, a train is followed, or your own train is near or on its way | It waits. By hand it still works, after a word of warning | `neverWhileTheAppIsNeeded` (phone) |
| Android does not let it install yet, or is older than 12 | One tap is asked for, with the reason | `fetchedByItselfAndWaiting` (phone), `updating` |
| The line breaks, or the app is closed, during the download | It goes on from the same place | `aBrokenDownloadGoesOnAndAFalseOneIsRefused` (phone) |
| The file is shorter than it is said to be | Given up after a few tries, so it never eats up mobile data | `aShortFileIsGivenUp` (phone), `updating` |
| The file is damaged, signed by a stranger, or another version than it says | Thrown away. Yours stays | `aChangedFileIsRefused`, `aBrokenDownloadGoesOnAndAFalseOneIsRefused` (phone), `updating` |
| The description points somewhere else | Refused | `anythingElseIsRefused` (rules) |
| The new version finds the saved data damaged | The encrypted copy from just before the update takes its place, and the owner is told. It is deleted after three days | `aDamagedStoreComesBackFromTheCopy` (phone) |
| A long swipe over the page begins on a switch | It scrolls. No switch is turned | `swipingTurnsNothing` (phone) |
| The first start after an update takes long, because the map is made ready anew | The app opens at once, and the map follows behind it | `updating` fails if the app ever stands still |
| Something in the app is broken | "Install this version again" puts it in place once more; the data stays | `updating` |
| Uninstalled, and installed again | With "Keep app data" everything is back | `updating` |
| No internet, or GitHub is down | Said in words, tried again later | `withoutInternet` (phone) |

## Before a journey

| Situation | What Railcomet does | Test |
| --- | --- | --- |
| Two stations are easily mixed up: Egmore and Central | Every reminder names the right one and the wrong one: "from Chennai Egmore, not MGR Chennai Central" | `theStationThatIsMixedUpIsNamed` (rules), `theDaysBefore` (phone) |
| You are standing at the wrong station | Says so at once, how far the right one is, and whether the train also stops where you are | `standingAtTheWrongStation`, `atTheWrongStationWhereTheTrainStopsToo` (rules), `atTheWrongStationAndThenAtTheRightOne` (phone) |
| The phone's position is rough or old | It proves nothing, so nobody is told that they are at the wrong station | `aRoughPlaceProvesNothing`, `anOldPlaceProvesNothing` (rules) |
| Traffic gets worse while you wait | "Leave in …" comes earlier. The way is worked out again in the last hours | `moreTrafficMovesItForward` (rules) |
| The train is late | The time to leave moves too, but only part of a reported delay is trusted, because trains catch up. The timetable's hour is named first and the report beside it | `aLateTrainIsOnlyTrustedInPart`, `whenTheTrainIsLateNobodyHasToHurry`, `aReportIsNoNewTime` (rules), `aReportedDelay` (phone) |
| The railway sets a new time, later or earlier | Every reminder moves with it | `theRailwaysNewTime`, `aTrainThatLeavesEarlier` (rules), `aNewTimeMovesEverything` (phone) |
| The new time lies after midnight | Both dates are named, and the reminders come on the right evening | `aNewTimeAfterMidnight` (rules) |
| The train is cancelled, or does not come to your station | Nobody is sent to the station. The page says to stay home and leads to other trains | `nobodyIsSentToATrainThatDoesNotCome` (rules), `aCancelledTrainCallsNobodyToTheStation` (phone) |
| You will not make it to your station | Says so, and names a later stop of the same train that you can still reach, with the rule for changing the boarding station | `tooLateForTheStationButNotForTheTrain` (rules) |
| You booked the ticket for somebody else | "I'm not travelling" on the first reminder, or a switch on the page, ends the reminders. Changes of the train still come | `aTicketBookedForSomebodyElse` (rules), `aTicketForSomebodyElse` (phone) |
| You delete the ticket | Its reminders go with it | `aDeletedTicketTakesItsRemindersWithIt` (phone) |
| You have left already | One tap ends the reminders about leaving | `whoeverIsOnTheWayIsLeftInPeace` (rules), `timeToLeave` (phone) |
| You pass the station hours before, or go home once more | That is not taken for being there. The reminder to leave still comes | `passingByIsNotBeingThere` (rules), `passingTheStationOnTheWayHome` (phone) |
| The app may not know where you are | It uses the starting place you saved, or says when to be at the station and claims nothing about the way | `withoutAnyPlaceTheWayIsLeftToPlan` (rules), `refusalsAreExplained` (phone) |
| You are in another city | Starts from the place you usually start from, or says how far away you are. No leaving time is made up, and "too late" is said only when even a flight would not do | `farAwayIsNotTooLate` (rules), `farFromEveryStation` (phone) |
| No seat after the chart | Nobody is sent to the station with a waiting ticket. The page says what still helps | `whoeverGotNoSeatIsNotSentToTheStation` (rules), `aTicketWithoutASeatAndAJourneyThatIsOver` (phone) |
| The chart is due | Reminds you to look. It looks by itself only if you switched that on, at most three times | `theChartIsLookedUpOnlyWithAYes` (phone) |
| Two journeys in a row, from different stations | Says how long the change takes and warns when it is tight. Nobody is told to leave home while still on the first train. When that one is late, the time left is worked out anew and said again if it gets worse | `changingInChennai`, `nobodyIsHurriedWhileStillOnTheTrainBefore`, `theTrainBeforeIsLate` (rules), `twoTrainsInARow` (phone) |
| An early train | The reminder on the evening before names the hour to get up, and one tap hands it to the phone's clock app | `anEarlyTrainNeedsAnAlarm` (rules), `anEarlyTrain` (phone) |
| A train after midnight | "Tonight at 00:15", with both dates, and the reminders come on the evening before | `aTrainAfterMidnightBelongsToTheEveningBefore` (rules) |
| The ticket and the timetable name different times | The earlier one of that day counts, and both are shown. When they are hours apart, the reminder says that something is wrong | `twoTimes` (rules) |
| A special train without known times | Reminds you of the day and says that the time is not known | `aTrainNobodyKnowsTheTimesOf` (rules) |
| Live traffic is not set up on the server, or its month is used up | The app's own estimate, called an estimate. The server is not asked again for an hour | `without a key the app is told so…` (server), `aServerWithoutTheKeyIsNotAskedAgainAndAgain` (phone) |
| Live traffic is not wanted | No position leaves the phone | `liveTrafficOnlyAfterAYes` (phone), `a place leaves no trace…` (server) |
| Quiet hours | Hold back what can wait. "Leave now" is never held back | `quietHoursHoldBackOnlyWhatCanWait` (rules) |
| Notifications are switched off when a reminder is due | It does not count as said. Once they are allowed, it comes if it still helps | `notificationsSwitchedOnInTime` (phone) |
| The phone is locked | A reminder names the coach, never the berth, a passenger or the PNR | `theDaysBefore` (phone) |
| The phone restarts | The next reminder is set again before anybody opens the app | the restart run on the phone |

## Timetables

| Situation | What Railcomet does | Test |
| --- | --- | --- |
| Your own timetable file, or a wrong file | Adds it in one step, or changes nothing | `aTimetableFileIsAddedInOneStepAndAWrongOneChangesNothing` (phone) |
| The private timetable on your server | Comes by itself, works without internet, is not sent twice, and goes when you take it off | `thePrivateTimetableComesAndGoesByItself` (phone), `the private timetable…`, `a stranger gets no timetable…` (server) |
| The printed list lacks small stops, or is from last year | The fuller list replaces it when you open the train. Until then the page says that the times may have changed | `thePrivateTimetableComesAndGoesByItself` (phone), `aStopMissingFromThePrintedBookIsStillMatched` (rules) |
| Newer times arrive while an alarm is set | The alarm moves with them. A list that lacks your station is not taken until the journey is over | `newerTimesMoveTheAlarmAndNeverLoseIt` (phone) |
| Distances missing in a timetable | Fills the gaps from the map and keeps the stops in order | `missingDistancesKeepTheOrderOfTheStops` (rules) |
| A booking message is shared to the app before it was ever opened, or while Android rebuilds its screen | The ticket is saved once and waits behind the start page | `aSharedTicketSurvivesARebuiltScreen` (phone), `release-check.sh` in the signed app |
| The page changes while a finger still pulls the panel | The panel lets go and opens the new page, so the keyboard does not cover what was found | `aPageThatChangesUnderTheFinger` (phone) |
| New trains arrive while a screen reads the list | Both carry on | `theListCanBeReadWhileTrainsComeIn` (rules) |
| "Chennai Central to Avadi": the local trains there have a station code of their own | Both parts of Central are offered, and the page from Central leads to the local trains | `localTrainsAndTheMetro` (phone), `aCityMeansItsMainStation` |
| A service refuses one kind of question on its free plan (RailRadar: PNR, seats, fares) | It is not asked that again, and goes on answering everything else | `one refused kind of question does not switch the service off for the others` (server) |
| A PNR nobody knows, or one the railway has deleted after the journey | "Not accepted", why, and the way to the official page | `a PNR is asked of irctc.dev only, and an unknown one is explained` (server), `aPnrIsFoundHoweverItIsTyped` (phone) |
| Loko turns the phone away, is slow, or answers in another form or about another ticket | Nothing of it is shown. The question goes to irctc.dev | `nothingOddIsShown` (rules), `lokoIsAskedFirstAndNamed` (phone) |
| A seat came from Loko | "Train data by Loko" stands on every page that shows it and opens its website; a reminder says so too | `lokoIsAskedFirstAndNamed` (phone) |

### Local trains

| Case | What happens | Test |
|---|---|---|
| No internet, or the server is down | The saved timetable is shown with its age | `localTimesWithoutInternet` (phone) |
| The server has only half the lists | The better timetable on the phone stays | `localTimesWithoutInternet` (phone) |
| A train runs on after midnight, also across two lists | It counts for the evening it began | `afterMidnightTheLastTrainStillCounts`, `theOrderOfTheListsDoesNotMatter` (rules) |
| Sundays, and trains that skip Saturdays | They have times of their own | `sundaysHaveTimesOfTheirOwn`, `aTrainThatRunsOnFewerDays` (rules) |
| A train too quick to stop everywhere | "Fast train, may not stop" at the stations in between | `aQuickTrainPromisesNothingInBetween` (rules) |
| Trains from Chennai Beach to the west and north | They go by Royapuram and never show Central | `trainsFromTheBeachMissCentral` (rules) |
| A distance at the edge of a fare step | Both fares are shown | `fares` (rules) |
| Two stations with the same name chosen, or none in the city | Said in words | `faresAndTickets` (phone) |

## What a test phone cannot prove

- Real masts along the line, real GPS inside a coach, and how loud each phone's alarm is.
- How Samsung, Oppo and Poco treat apps in the background. The page "Will alerts reach me?" gives the steps for each brand and sends a test alert.
- Google sign-in with a real account. The tests use a pretend Drive.
- How Play Protect treats the downloaded app on a real phone in India. The setup guide has a way in by USB cable.
- What happens when Android closes the app at the very moment you choose a file in its file picker. The app then opens as usual and you choose the file again.
- How soon a real notice arrives. That is what the trial week measures.
