# Seats, berths, statuses and railway messages

How Railcomet reads a ticket and where it says a seat is. Collected on 27 December 2026. Code: `Coach.kt`, `Bookings.kt` and `Tickets.kt` in `core`. Tests: `CoachTest`, `BookingsTest`, `TicketsTest`; `coaches.tsv` holds every plan number by number.

## The rules

1. The word printed on the ticket or chart (`LOWER`, `SU`, `WINDOW SIDE`) counts more than any plan. When a word and every plan disagree, the word is shown and nothing is drawn.
2. A place is drawn only when every coach type of that class has the same berth at that number, or when the ticket prints the word. Otherwise the app says that it is not certain.
3. A number in a queue (`RAC 5`, `WL 38`) is never a seat. It has its own words and never reaches the drawing.
4. Every passenger has a status of their own. One booking can hold confirmed, RAC, waiting and cancelled people at the same time.
5. What the app does not know is shown in the railway's own words, never guessed.
6. No chart time is promised and no refund is worked out, because both rules changed several times in 2025 and 2026.

## Coach plans

| Class | Coach letter | Numbers | Pattern | How sure |
|---|---|---|---|---|
| Sleeper SL | S | 72 or 80 | Eight to a bay: lower, middle, upper, lower, middle, upper, side lower, side upper | High |
| AC 3 tier 3A | B | 64 or 72 | The same eight | High |
| AC 3 economy 3E | M | 80 (83 as built) | The same eight | High up to 80 |
| Garib Rath 3A | G | 81, 78 or 80 | Nine to a bay in the older coaches, with a side middle berth; eight in the newer ones | Drawn only when a word is printed or all agree |
| AC 2 tier 2A | A | 46, 52 or 54 | Six to a bay: lower, upper, lower, upper, side lower, side upper | High, except 45, 46, 51 and 52, which differ |
| First AC 1A | H | 24, 22 or 18 | Odd numbers lower, even numbers upper, in cabins of four and two | High for the berth. The cabin letter only when all types agree |
| Half and half | HA, HB, AB | | Numbers start again in each half, so the class decides | Medium |
| AC chair CC | C | 78 or 73 | 1 to 4, then rows of five from 5 | Windows are certain, middle and aisle are not |
| Double-decker CC | C | 120 | Three levels | Medium |
| Garib Rath chair | J | 102 | Rows of six | Medium |
| Executive EC, EA | E, K | 46, 52 or 56 | Rows of four | High |
| Second sitting 2S | D | 108, 102 or 106 | Rows of six | Windows only where all agree |

Not drawn, because nobody has published the numbers: the Vande Bharat sleeper trains, Vistadome coaches and the second sitting coaches of the Jan Shatabdi trains.

Number 1 can be at either end of the coach. The app therefore says "Bay 6, counted from berth 1" and never "the bay at the front".

Checked against: the railway's own online chart of one train (all 104 berths of its SL and 1A coaches fit), the berth words on 31 published sample tickets, and public seat drawings from several sites. The sources disagree on the length of some coaches; `CoachTest` keeps both.

## Statuses

| Written | Meaning in the app |
|---|---|
| `CNF/S5/42/MIDDLE`, `S5 42`, `S5,42`, `CNFB1/14UPPER` | Confirmed, with the seat |
| `CNF`, `CNF/H1`, `CNF/B2/0` | Confirmed, place not named. A place known from the ticket stays; otherwise the page offers to type it in |
| `CNF 42`, `CNF/42`, `CNF (42)` | Confirmed, with the number but without the coach. The coach comes from its own field of the answer, or from the ticket kept on the phone when that names the same number. Without either, the number is lit where it is in every coach of that class |
| `CNF S5 42 PT`, `CNF/S5/BERTH 42` | Confirmed, with the seat, also when other words stand beside it |
| `RAC 5`, `RAC/12/GN` | May travel. Place in the queue, no berth number yet |
| `RAC/S7/31`, `RC, S6.47` | May travel, on a side lower berth shared by two people. Two people then have the same number, and that is right |
| `WL 38`, `GNWL`, `RLWL`, `PQWL`, `RSWL`, `RQWL`, `TQWL`, `RLGN` | Waiting. After the chart: no berth was given |
| `NOSB` | A child on a child's fare, without a berth. Final, not a waiting status |
| `CAN`, `CAN/MOD` | Cancelled. An old seat beside it no longer counts |
| `NT`, `TDR`, `RELEASED` | Did not travel, refund claimed, moved to another place |
| Anything else | The railway's own word, with the advice to ask 139 |

`0`, `-1` and `--` mean that nothing has been given yet. When waiting passengers have confirmed companions on the same ticket, the sources disagree on whether they may board, so the app says to ask the ticket examiner.

## Layouts of tickets

On 29 December 2026 the reader was run on every ticket layout that could be found on public pages: about seventy tickets from 2016 to 2026 and the forms of messages in public code. The tickets belong to other people, so none of them is kept here. Only the layouts are, with made-up people and numbers, in `FormsTest`.

| Layout | What is special |
| --- | --- |
| IRCTC slip of today (ERS) | Three stations without labels: booked from, boarding, to. A long name pushes its cell up or its code to the next line. When the order can mean two things, the stations stay empty and the PNR check fills them |
| The same slip in a narrow column | One status over up to five lines: `CNF`, `/S2`, `/34`, `/SIDE`, `LOWER` |
| Cancellation slip (ECS) | Looks the same; the second status is `CAN` |
| Ticket until about 2022 | Every station has a label. "Boarding At" and "Resv. Upto" count more than "From" and "To" |
| Tickets of state offices | Both statuses before one place: `CNF/CNF/ A1/ 7/ LB` |
| Travel sites and agents | Dates as `5 Jan 2027`, class without a code, "Boarding From" instead of "Booked From", coach missing: `CNF/24/NA` |
| The booking mail, printed | The journey stands in the subject line; the time stands above its label |
| Times not known yet | `Departure* N.A.`; the year of the day can fall onto another line |
| Hidden letters | Some PDFs keep plain letters in a private part of the alphabet or write "fi" as one sign |
| Double-decker | The coach has a floor: `C11U` and `C11L` are both coach C11 of the train |

The same tickets were also turned into pictures and read with the letter recognition of the app. Strokes of the table, words that ran together and letters where only a number can stand (`CNF/BS/7`, `WL/SS`) are put right inside a passenger's line and nowhere else. A line that is half lost still counts as somebody on the ticket. No picture gave a wrong seat.

What stays empty: stations given by name only when this phone does not know the name, and parts that are cut off or blurred in the paper itself.

## Messages

| Message | Read as |
|---|---|
| Booking (`PNR:…,TRN:…,DOJ:…`, ends with `-IRCTC`), five layouts since 2011 | A ticket |
| Chart (`PNR-… Trn:… P1-B1,1 P2-RAC,5`, ends with `IR-CRIS`) | New seats for everybody it names. Somebody it leaves out is marked as not in the message |
| Chart with "tickets are not confirmed, automatic refund" | Cancelled |
| "PNR … ticket cancelled", "has been cancelled" | Cancelled when one person is on the ticket. With several, the app asks, because the message does not say for whom |
| New boarding station | Station, date and time change, seats stay |
| "Running late by 02:05 hrs" | Shown with the ticket. 02:05 is not a departure time |
| Meals, codes, advertising, unreserved tickets | Not a ticket |
| Ticket PDF, the text of its square code, the booking e-mail, the ticket card of the IRCTC app | A ticket |

No published sample was found for a partly cancelled ticket, a cancelled, rescheduled or diverted train, an upgrade, the Vikalp scheme or messages in Hindi. Those are shown word for word on the ticket, and the seat stays until the PNR is checked.

**Who may write.** Only messages from the railway's own sender names (`IRCTC…`, `IRSMS…` with the usual letters around them, and 139) can change a ticket. A message from anybody else can add a complete ticket, marked as passed on, and can never change or cancel one. A message about a refund or a claim with a link that is not the railway's is not read at all, and the app says why.

**Which message wins.** What is later in the life of a booking: PNR check and chart, then the booking message. Sharing an old message again does not bring back an old seat. An answer that says only "confirmed", without coach and berth, never takes away a place that is already known: the place from the ticket stays and the app says that it is from the booking. Another coach, another standing or another class does take it away.
