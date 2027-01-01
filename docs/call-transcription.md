# Call Transcription

Optional, and off by default. Each recorded call is turned into text **on the phone** and added to the CRM as its own note. No audio or text goes to any server except your own CRM.

## Turning it on

1. Open **Settings → Call transcription** and switch it on.
2. The phone downloads the speech model once (265 MB). It waits for Wi-Fi unless you tap **Download now, on any network**.

It needs a 64-bit phone. Other phones show a message instead of the switch.

## What happens to a call

1. The call ends. The recording uploads and the call is logged exactly as before; transcription never delays this.
2. The phone keeps its own copy of the recording and transcribes it in the background, also when offline. It pauses while the battery is low.
3. A note titled `Call transcript, <date and time>` is added to the lead or deal, with **Speaker A** and **Speaker B** labels. The rep's wrap-up note on a lead or deal is separate and is never changed.
4. The phone deletes its copy of the audio after transcribing, and the text once the note is in the CRM.

| Case | Result |
| --- | --- |
| Call shorter than 10 seconds, or nobody speaks | No note |
| Number has no lead or deal | The transcript goes on the CRM call log itself, below the rep's own note if there is one |
| Call not in the CRM yet | The transcript stays on the phone up to 30 days, then is deleted |
| Number matches only a Contact | Also goes on the call log, because Frappe CRM shows notes on leads and deals only |
| Phone restarts or Android stops the work | It carries on from the last finished part |
| A recording fails three times | Given up on; the count and reason show in Settings |

## Limits

- **Expect mistakes.** On test calls about half the words differed from a cloud transcript. It is good for the gist of a call, not for exact prices, quantities or dates. Every note says so.
- The model was trained on Tamil-English phone calls. Other languages will be poor.
- Labels mark where the voice changes. They do not know who the rep is, and can swap.
- If the recording holds only the rep's side, so does the transcript. See the [Device Setup Guide](device-setup-oem-guide.md).
- Anyone who can read the lead's notes, or the call log, can read the transcript. To keep personal calls out, block the number or set the privacy filter to CRM contacts only. The CRM user needs **Create** permission on `FCRM Note`.

## For developers

- Code: `com.example.transcribe` (queue, chunking, note format) and the `:whisper` module (whisper.cpp v1.9.6, fetched by CMake at build time and pinned by checksum). The build needs NDK `25.2.9519653` and CMake `3.22.1`; Gradle installs both if the SDK licences are accepted.
- Transcripts live in their own database, `onebook_transcripts.db`, so the main database needs no migration.
- To change the model, upload it under a **new file name** and update `TANGLISH_MODEL` in `SpeechModel.kt` with its size and SHA-256. Phones download the new file and delete the old one.
