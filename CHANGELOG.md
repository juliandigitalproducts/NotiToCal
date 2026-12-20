## 0.1.14

### English

- Long titles and descriptions in Settings wrap onto more lines so you can read them on narrow screens.
- Short messages about meals, pickups and medical appointments now lead to more accurate calendar suggestions.
- The notification access notice now uses the correct word for a single day when history is kept for only one day.
- Calendar suggestions now recognise more places in English invitations, travel messages and family plans. Check the suggested place before saving the event.

### Deutsch

- Lange Titel und Beschreibungen in den Einstellungen brechen jetzt um. So kannst du sie auch auf schmalen Bildschirmen lesen.
- Kurze Nachrichten über gemeinsame Mahlzeiten, Abholzeiten und Arzttermine führen jetzt zu genaueren Terminvorschlägen.
- Wenn du den Verlauf nur einen Tag speicherst, verwendet der Hinweis zum Benachrichtigungszugriff jetzt die Einzahl.
- Terminvorschläge erkennen nun mehr Orte in englischen Einladungen, Reisenachrichten und Verabredungen mit der Familie. Prüfe den vorgeschlagenen Ort vor dem Speichern.

## 0.1.13

### English

The app is the same as 0.1.12, which was not published on GitHub. This release also brings the README in English.
Everything that is new since 0.1.11:


#### Fewer wrong appointments
- **Missed calls stay out of your calendar.** A text from your voicemail ("… tried to call you at 18:32") is no longer
  added as an appointment.
- **Notifications about something that already happened** are no longer mistaken for appointments, for example "Your
  card was used at 9:58" or "Julian added you to a group at 10:03".
- **Stories about yesterday** ("Yesterday at 6pm I was at the dentist") no longer create an appointment for today.
- **Opening hours and hotline times** ("Open Monday to Friday, 9 to 5") no longer create an appointment.
- Fewer suggestions from sales messages like "20% off all coats until Sunday" in German.
- A phone number in a title stays in the title, instead of leaving you with "Call with" and no one.

#### Other fixes
- **Invitations to eat at someone's place** ("Dinner at ours on Friday at 7pm") are suggested again.
- **A meeting that is starting now** ("Meeting starts now, 10:00") is put on today instead of tomorrow.
- **The AI duplicate check only says "duplicate" when the AI did.** Before, appointments could be marked as sure
  duplicates and offered for merging without any answer from a model.

#### On-device AI
- **Much more reliable results.** The model on your phone no longer answers at random: the same message now gets the
  same kind of answer, with far fewer made-up titles. It also answers faster.
- **It asks when in doubt.** If only the model is sure that something is an appointment, NotiToCal suggests it instead
  of adding it automatically.

#### AI access in your home network
- **You choose the Wi-Fi networks.** AI access only runs in networks you have allowed under Settings › AI access, so it
  stays off in a hotel or café.
- **More changes wait for your approval.** An assistant can adjust times, thresholds and the display on its own.
  Everything else, such as automatic adding or location recording, waits until you approve it. Assistants no longer see
  your home location, mail accounts or phone number in the settings.
- AI access stays responsive when another device on the network opens very slow connections.

#### Other
- The app is a little smaller.

### Deutsch

Die App enthält alle Änderungen aus 0.1.12 und eine englische Anleitung. Verpasste Anrufe, Öffnungszeiten und vergangene Ereignisse führen seltener zu falschen Terminen. Bei unsicheren Vorschlägen fragt die App nach. Du bestimmst, in welchen WLANs Assistenten zugreifen dürfen.

## 0.1.12

### English

#### Fewer wrong appointments
- **Missed calls stay out of your calendar.** A text from your voicemail ("… tried to call you at 18:32") is no longer
  added as an appointment.
- **Notifications about something that already happened** are no longer mistaken for appointments, for example "Your
  card was used at 9:58" or "Julian added you to a group at 10:03".
- **Stories about yesterday** ("Yesterday at 6pm I was at the dentist") no longer create an appointment for today.
- **Opening hours and hotline times** ("Open Monday to Friday, 9 to 5") no longer create an appointment.
- Fewer suggestions from sales messages like "20% off all coats until Sunday" in German.
- A phone number in a title stays in the title, instead of leaving you with "Call with" and no one.

#### Other fixes
- **Invitations to eat at someone's place** ("Dinner at ours on Friday at 7pm") are suggested again.
- **A meeting that is starting now** ("Meeting starts now, 10:00") is put on today instead of tomorrow.
- **The AI duplicate check only says "duplicate" when the AI did.** Before, appointments could be marked as sure
  duplicates and offered for merging without any answer from a model.

#### On-device AI
- **Much more reliable results.** The model on your phone no longer answers at random: the same message now gets the
  same kind of answer, with far fewer made-up titles. It also answers faster.
- **It asks when in doubt.** If only the model is sure that something is an appointment, NotiToCal suggests it instead
  of adding it automatically.

#### AI access in your home network
- **You choose the Wi-Fi networks.** AI access only runs in networks you have allowed under Settings › AI access, so it
  stays off in a hotel or café.
- **More changes wait for your approval.** An assistant can adjust times, thresholds and the display on its own.
  Everything else, such as automatic adding or location recording, waits until you approve it. Assistants no longer see
  your home location, mail accounts or phone number in the settings.
- AI access stays responsive when another device on the network opens very slow connections.

#### Other
- The app is a little smaller.

### Deutsch

Verpasste Anrufe, Rückblicke, Öffnungszeiten und Werbung führen seltener zu falschen Terminen. Einladungen zum Essen und gerade beginnende Treffen werden besser erkannt. Die lokale Erkennung liefert gleichmäßigere Ergebnisse. Du bestimmst die erlaubten WLANs und bestätigst mehr Änderungen selbst.

## 0.1.11

### English

#### Online meetings
- **Meeting links end up in the appointment:** Links to Zoom, Microsoft Teams, Google Meet, Jitsi, Webex, GoTo Meeting,
  Whereby, BigBlueButton and other services now appear in the location field and at the top of the notes, together with
  the meeting ID and passcode. If an invitation contains the same link twice, NotiToCal adds it once.
- **Invitation as a separate message:** If the invitation arrives as its own message in the same chat shortly after an
  appointment was announced, NotiToCal completes that appointment instead of creating a second one. This also works if
  the link comes first and the day and time follow. If several appointments fit, nothing is assigned automatically and
  the invitation appears as a suggestion.
- **The topic becomes the title:** If an invitation names a topic, the appointment is named after it.
- With "Keep message text" turned off, the link only appears in the location field.
- Completing an appointment with a separate invitation also works for messages from a connected Telegram account.
- Zoom invitations with a German time format like "Zeit: 01.Jan..2026 06:30 PM" get the right day and time.

#### Dates, titles and notes
- **"Today" and "tomorrow" next to the time count:** If a message names a relative day right next to the time and
  another date that is only a deadline, the appointment is set on the relative day.
- **Deadlines no longer move an appointment:** A registration deadline or "by …" next to an appointment is not taken as
  its day. The deadline goes into the notes instead. A message with only a deadline still becomes a task due that day.
- **Cleaner titles:** Words like "today" or "tomorrow", remarks in brackets, unclosed brackets and links are left out.
- **What it's about is at the top of the notes:** If someone writes what the appointment is about, that is the first
  line of the notes.
- The "Focus" style no longer adds a "Focus time" line to meetings and calls.

#### AI assistants in your home network (new)
- **AI access:** Under Settings › AI access you can let AI assistants find and use NotiToCal in your home network. It
  is off by default and only works in your own Wi-Fi or LAN.
- **Separate access per assistant:** Create an access for each assistant and choose what it may do: read anonymized and
  suggest entries, only adjust settings, only read, or everything. You can revoke an access at any time.
- **Anonymized:** The assistant sees names, links, email addresses and phone numbers as placeholders only. If it sends
  them back, NotiToCal fills in the real values on your device. For "Read only" access you can turn this off.
- **Nothing leaves without you:** If an assistant wants to change something that would send data elsewhere, such as a
  destination or a service, the change waits for your approval.

#### On-device model
- A model that has finished downloading is selected automatically, even if you closed the model page before.
- Clearer messages when no model can be used: whether none is selected or the model file is missing, and that you can
  fix it under "Models".

### Deutsch

Onlinebesprechungen lassen sich leichter übernehmen. Datum, Titel und Notizen werden genauer erkannt. Du kannst einen Assistenten im Heimnetz nutzen oder Nachrichten direkt auf dem Gerät auswerten.

## 0.1.10

### English

#### Privacy and permissions
- **A clear explanation before notification access:** Before NotiToCal asks Android for access, the app shows which data
  it reads, what for, where it is processed and how long it is kept. Android's settings only open after you tap "Agree".
- **Approximate location by default:** Your home location and the address search now only need your approximate
  location.
- **Location history explains itself first:** The app asks for your precise location only for the optional location
  history, after explaining what is stored. Inaccurate positions no longer end up in the history.
- **Play Store version:** Location history only remembers places while the app is open, plus what you import from your
  Google Maps Timeline. The versions from GitHub still record in the background as before.

### Deutsch

Bevor du den Benachrichtigungszugriff erlaubst, erfährst du, welche Daten die App liest, wo sie verarbeitet werden und wie lange sie gespeichert bleiben. Für die Ortssuche genügt standardmäßig dein ungefährer Standort.

## 0.1.9

### English

#### New languages
- **Japanese, Chinese (Simplified), Russian and Turkish:** The app is now available in these four languages, 11 in total.
  NotiToCal also finds appointments in messages in these languages, for example "明日15時に渋谷で打ち合わせ",
  "Встреча в пятницу в 15:00 в офисе" or "Yarın saat 14:00'te toplantı var".
- All examples in the style picker are available in every app language.

#### Styles
- **Three new styles:** "Group chat" (💬, place on top, then who wrote what), "Overview" (time, place and notes below
  each other) and, for tasks, "With due date" (⏰).
- Missing details no longer leave empty lines like "📍" or "Location:". Note lines like "Bring:" stay in every style.
- If the time or place of an entry changes later, the style shows the new details.
- Long titles are shortened cleanly in the preview and stay complete in your calendar.

#### Conversations and group chats
- **Follow-up messages are applied:** If someone writes "let's make it 8pm" or "at Café Lotte" shortly after, NotiToCal
  updates the appointment it just found instead of creating a second one.
- **Cancellations in a chat:** "Sorry, we have to cancel" dismisses the suggestion that is still open. Entries already
  in your calendar are not touched.
- A day mentioned in the conversation ("Saturday works for me") is used, even if the time only comes later.
- The title names what the conversation is about ("Christmas market with Kai and Nina") instead of a meeting point.

#### Detection
- NotiToCal now also understands short forms, rescheduling ("move it to Sunday 7pm"), typos and occasions like
  "for dinner", "coffee", "retro" or "pub quiz".
- **Parcel messages:** An announced delivery window ("arrives tomorrow between 10 and 1") still becomes an appointment.
  "Has been delivered" no longer does. AI models now follow the same rule.

#### Places
- Abbreviations like "Str.", "Bhf." or "Hbf." and incomplete addresses are recognized and spelled out for the search.
- Rooms ("room Atlas"), meeting points and a venue in front of an address ("Café Lotte, Hauptstr. 3") are used as the
  location.
- "At mine", "at the office" or "at grandma's" are only completed from places NotiToCal already knows and never
  searched on the internet. Online meetings no longer get a made-up location.

#### Titles and notes
- **Titles say what, with whom and where:** Instead of a cut-off sentence from the chat, an appointment is now called
  "Lunch with Sam at Rosie's" or "Coffee with Jonas at Café Mondschein". A phrase that already reads like a title stays.
  Senders that are not a person (a practice, a delivery service) still appear in brackets.
- **First names only, without emoji,** in titles ("Cinema with Anna and Lukas"). With "Sender in title" turned off, these
  names disappear too.
- **Notes fit the appointment:** Above the message you see who sent it and through which app. If the time is only
  estimated ("tonight" → 19:00), the notes say so. An appointment put together from several chat messages gets all
  messages about the plan as notes, not just the last one.
- **Fewer wrong appointments:** A weekday in the past ("she was already here on Monday") no longer becomes next Monday.
  An appointment that someone has yet to set up ("I'll send you an invite") is not added without a time.
- **Estimated times are never added automatically.** NotiToCal asks you first.
- An appointment put together from a chat now correctly explains why it was not added automatically.
- The duplicate check compares titles without sender names, so short titles from the same sender are no longer treated
  as related too quickly.

#### Backup and switching phones
- **You choose what goes into the backup:** Credentials, location history, message history, duplicate history, widget
  settings, screenshots and on-device models can each be included or left out. Settings, sources, destinations and
  rules are always included.
- **You also choose what to restore:** The app shows what a backup contains and you take only the parts you want, for
  example just the message history onto a phone that is already set up. Parts you leave out stay as they are. The app
  only asks for the password if a selected part needs it.
- A backup can now include your **message history**, which is what **Statistics** and the **home screen** are built
  from. After switching phones both are back instead of starting empty. The history contains message texts and senders,
  so like the location history it is only stored encrypted with your backup password.
- **Screenshots and thumbnails** of your entries can be included, also encrypted only.
- **Downloaded on-device models** can be included, so you don't have to download them again. A selected model is
  selected again after restoring.
- **Widget settings** (look, calendars, buttons) are included. On the new phone, a newly placed widget of the same kind
  gets these settings automatically.
- With images or models the backup is a ZIP file, without them it is still a JSON file.
- The app shows progress while creating and restoring a backup.
- Restoring the same backup twice creates no duplicate entries, and entries already on the new phone are kept. Restored
  messages are not added to your calendar again if they arrive a second time.
- If a backup has no message history (all backups from NotiToCal 0.1.8 and older and from CalNotifAI), the app tells you
  after the import. Statistics and the home screen then start empty.
- Older backups can still be restored as before.

### Deutsch

Weitere Sprachen und Darstellungsoptionen stehen bereit. Terminvorschläge aus Gruppenchats enthalten passendere Orte, Titel und Notizen. Mit einer Sicherung kannst du deine Einstellungen auf ein neues Telefon übertragen.

## 0.1.8

### English

**A fresh start with version 0.1.8.** Older versions were removed for compatibility reasons. Please reinstall with this
version if your old one won't update.

NotiToCal turns notifications, screenshots, voice messages and shared text into appointments and tasks. This version
comes as two Android packages: `arm64-v8a` for practically all phones since 2019 and `armeabi-v7a` for older 32-bit
devices. Android 12 or newer is required.

#### New in this version
- You can restore backups from the previous app **CalNotifAI** (all known backup formats) and from older NotiToCal
  versions. They are brought up to date automatically during the import.
- If a file is not a readable NotiToCal or CalNotifAI backup, the app says so and changes nothing.
- Better detection, also when an appointment is spread over several chat messages.

#### Where NotiToCal reads appointments from
- **Notifications** from apps you choose, e.g. WhatsApp (also Business), Signal, Telegram, Threema, SMS and RCS, Gmail,
  Outlook, Teams, Slack and Discord. Group chats can be excluded.
- **WhatsApp, SMS/RCS and Telegram** with their own filters ("all except …" or "only …" for groups, contacts and
  senders), flood protection, and one-time and security codes are filtered out.
- **Email via IMAP** (read-only, several accounts, selectable time range).
- **Telegram** through your own bot or the Telegram user API with a Telethon bridge (instructions in the app, also runs
  in Termux on your phone).
- **Screenshots** from folders you choose, optionally only from certain apps. Text recognition on the device (ML Kit),
  with vision AI or both combined. Images in notifications can be read too.
- **Voice messages** through the transcripts of the Anti-Vocale app, which NotiToCal picks up from its export folder.
- **Calendar invitations (.ics)** from a watched folder or through the share menu.
- **Share menu and clipboard:** send any text or an image to NotiToCal.
- **Widgets:** "Photo appointment" (take a photo and have it read) and an overview of your voice memos, customizable.

#### How NotiToCal detects appointments
- **Smart rules**, offline, in 7 languages. They understand things like "the day after tomorrow", "next Friday", time
  ranges, durations, deadlines, rescheduling and holidays.
- **AI on your phone:** download models like Qwen, Gemma, Phi or DeepSeek or import your own `.task` file. Your messages
  don't leave the phone.
- **AI services:** OpenAI, Anthropic Claude, Google Gemini, xAI Grok, Mistral, Groq, OpenRouter, DeepSeek or any
  OpenAI-compatible service. Keys are stored encrypted in the Android Keystore.
- **AI in your own network:** Ollama, LM Studio, oMLX, llama.cpp, LocalAI or vLLM.
- **Your own server** (PHP with MySQL/MariaDB) that holds the AI key and provides a calendar feed.
- A **pre-filter** only sends messages to the AI that look like an appointment or a task. If the AI fails, the rules
  take over.
- **Replacement list:** names and terms are replaced before every AI request and put back afterwards.
- **Strictness** in three levels or fine-tuned: automatic, ask or off per type, minimum confidence, quiet hours, blocked
  words and blocked senders.

#### Where your entries go
- **Your phone's calendar** (Google, Samsung, Exchange, DAVx⁵ and others) without a separate login, calendar apps,
  Tasks.org and OpenTasks, Google Tasks and Samsung Reminder.
- **Todoist, CalDAV** (e.g. Nextcloud, iCloud, mailbox.org), **Notion**, your own server with a calendar subscription,
  **webhooks** (e.g. n8n, Home Assistant, Make, Zapier), **Tasker, MacroDroid and Automate**, and sharing to any app.
- **AI routine:** an AI provider of your choice gets the entry and the message and carries out your instruction, such as
  preparing an agenda or drafting a reply.
- **Calendars by sender and topic:** rules by sender, keyword or AI description decide which calendar, list or
  destination an entry goes to. You can also apply the rules to existing appointments.
- **Templates** for the title and description of appointments and tasks.

#### Places and addresses
- "At the Italian place" or "to the dentist" becomes a real address, from past appointments, the location history on
  your phone and OpenStreetMap (Photon, Nominatim). Three modes from fast to thorough.
- Existing appointments without a full address can be completed later.
- Location history stays on your phone, either recorded occasionally or imported from your Google Maps Timeline.
- Optional: suggest an appointment when a message contains only an address (always asks first).

#### Duplicate appointments
- Finds similar appointments, also across calendars, and merges them into the best entry.
- AI can assess unclear cases. Holidays can be excluded.
- Merged appointments can be restored for 30 days.

#### Everyday use
- **Setup assistant** with configuration import, assistants for sources and destinations, a "How NotiToCal works" tour
  and a reminder while setup is not finished.
- **Confirm or dismiss** right in the notification, a history with editing, and an explanation of why something was or
  wasn't detected.
- **Battery saving:** process immediately, every 15 minutes, hourly, every 3 hours or at fixed times. Urgent messages
  right away, optionally only on Wi-Fi or while charging.
- **Statistics** with key numbers, time saved and activity.
- **Backup:** export and restore all settings, sources, destinations, rules and the duplicate history. Credentials and
  places only encrypted with a password.
- **CSV export** of messages, recognized text and voice messages, optionally with the entries found.
- **Self-test and bug report:** passwords, tokens and phone numbers are removed from it automatically.
- Material You with dynamic colors, light and dark, 7 languages (German, English, French, Spanish, Italian, Portuguese,
  Polish).

#### Privacy
- No account, no analytics of our own, no ads, no cloud of our own. With the rules or on-device AI, your messages stay
  on your phone.
- Sender names only go to the AI if you want them to, original texts only go to webhooks and your own server if you
  want them to.
- Excluded from Android backups. The licenses of all included components are listed in the app.

### Deutsch

Du kannst aus Benachrichtigungen Termine übernehmen und den Zielkalender wählen. Die App schlägt Orte vor und prüft, ob es einen Termin schon gibt. Du kannst festlegen, welche Nachrichten sie auswerten darf.
