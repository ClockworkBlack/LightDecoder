# Handover (2026-11-16, second session)

Branch: `ccr-b9245ae8-inefuw` (continues `ccr-b4eccc90-m97k4j`). No pull request has been opened.

## Priorities (user's direction, latest first)
1. App features first; **WhatsApp work is paused** (built and tested, untouched since); it comes next.
2. **Gmail: done in 0.5.0** (see below). **Discord: a web-view tab since 0.5.16** (see below; the user
   had earlier chosen "build with a warning", then "pause on Discord", and has now asked for
   the web-view tab only, with no bridge). **Instagram: skipped** (ban risk, like Messenger).

## 0.5.73.18 (versionCode 103) - an emoji in a contact's name shows

The owner's report: an emoji in a contact's name does not show in chats and contacts. No screenshot
seen; names are stored and shown as they come, and two gaps were found in the code:

- `Avatars.initials` took letters only ("❤️" -> "?", "Mom ❤️" -> "M"): a name's first emoji shows now,
  whole (`firstEmoji`), beside its first letter ("M❤️").
- The phone's contacts were read only by the new-conversation screen, and an iMessage chat kept its
  people's names from its last message. `RelayManager.refreshContacts` reads them after the link
  comes up (with the pictures, 20 s, at most hourly), and after every read `DirectLink.refreshNames`
  gives the iMessage chats' people the names they have now (`ArchiveRepository.renamePeople`).
- `nameOf` takes the newest of several stored contacts with the number (old entries are never deleted).
- Tests: ChatHelpersTest, TranscriptSyncTest (one each), ContactPhotosTest (extended).
- Next full update from the 0.5.74 line: **0.5.76 / versionCode 104**.

## 0.5.73.17 (versionCode 102) - a tapped contact opens its conversation though the phone gives none

The owner's report: tapping a contact says it is deleted or does not exist, while its thread opens
and sends as normal. From the code (no problem report seen): the new-conversation screen asks
`getOrCreateConversation`, which can come back SUCCESS with no conversation (see 0.5.73.9), and that
`not_found` read "Google could not find that. It may have been deleted on your phone."

- `RelayManager.startConversation`: for one person, when the phone gives none (or cannot be reached),
  the newest stored one-to-one conversation with them opens (`storedWith`, shared with `relocate`).
  Logged as "The phone gave no conversation for a contact: ...".
- With none stored, the screen says to message them once in Google Messages
  (`chat_start_no_conversation`), not that anything was deleted. Groups are not looked up here.
- Test: ReplacedConversationTest `aContactThePhoneGivesNoConversationFor...`.
- `LinkRound2Test.aLoadThatOutlivesAThreadSwitch...` is deterministic now: it holds the list's build
  (`ThreadActivity.beforeListBuild`) until the other chat is tapped. Its short list could be done before.
- Next full update from the 0.5.74 line: **0.5.76 / versionCode 103**.

## 0.5.73.16 (versionCode 101) - iMessages can be edited and unsent for an hour

The owner's wish: a longer time limit to edit and unsend, above all for what others send here.

- Received: an edit or unsend by the message's own sender is taken up to an hour after it was sent
  (`EditRule.IMESSAGE_WINDOW_MS`, `UnsendWindow.MS`; as before, 5 minutes more for clocks). Until now
  Apple's 15 and 2 minutes. An iPhone still offers its user only those, so later ones can come only
  from other apps. Five edits stay the most.
- The user's own: Edit and Unsend are offered for an hour through the library. Past Apple's times
  the edit box and a question before the unsend say the other iPhone may ignore it: whether one
  does, and whether Apple's servers pass it on, is not known here and not tried.
- WhatsApp's 15 minutes and what is handed to OpenBubbles (15 and 2) are unchanged.
- Next full update from the 0.5.74 line: **0.5.76 / versionCode 102**.

## 0.5.73.15 (versionCode 100) - a location someone sends shows as one and opens in Maps

The owner's wish: see and receive locations shared over iMessage. An iPhone's "Send My Current
Location" comes as "Current Location.loc.vcf" (`text/x-vlocation`), shown until now as a plain file.

- `chat/SharedLocation`: the coordinates (`ll`, `coordinate`, or a `q` that is a point) and the name
  from the file. The sender's own address is never opened: `geo:` with a pin, else Google Maps in the
  browser, both made from the coordinates. No map picture (it would tell a map server the place).
- `MessagesAdapter`: a pin, its name and "Tap to open in Maps"; `ThreadActivity.openLocation`.
- Live sharing (Find My) is not built: the library's functions (`getBackgroundFollowing`,
  `updateSecureLocationStates`, ...) are iCloud's, and this registration is by phone number, with no
  Apple Account. A Find My card tapped says so (`IMessageExtra.App.isFindMy`; the bundle id
  "com.apple.findmy..." is from memory, not seen in a report).
- Tests: SharedLocationTest (four), PicturesTest and IMessageBubblesTest (one each). The file's
  format is as commonly described, not from one received here. Not tried on a phone.
- Next full update from the 0.5.74 line: **0.5.76 / versionCode 101**.

## 0.5.73.14 (versionCode 99) - the library's "Send timeout" no longer marks a delivered message failed

The owner's problem report (Dec 21, on 0.5.73.13): three picture sends to one chat each logged
"library send FAILED: Send timeout; try again" about 16 s after the send started (the library's own
timeout, not `CONFIRM_TIMEOUT_MS`), and each showed "Not Delivered"; the iPhone got every one, and
each retry as one more copy. Texts to the same chat a few minutes earlier were confirmed. The
Google link had logged "internal: network error" at 08:58, so the phone's connection was likely poor.

- `DirectEngine.sendAndConfirm`: the library's "Send timeout" (`isSendTimeout`) is no failure by
  itself: Apple's SendConfirm is waited for as for any send; none within `CONFIRM_TIMEOUT_MS` ->
  `Unconfirmed` -> UNCONFIRMED ("may have been delivered"; a retry asks first).
- Still open: on the iPhone those pictures showed as JPEG file cards whose download did not finish.
  Not explained by anything in the report; pictures sent Dec 19-20 were confirmed. If it happens with
  a confirmed send, the MMCS upload is the place to look (`DirectEngine.upload`).
- Test: DirectLogicTest `theLibrarysSendTimeoutLeavesItOpenWhetherTheMessageWent`.
- Next full update from the 0.5.74 line: **0.5.76 / versionCode 100**.

## 0.5.73.13 (versionCode 98) - pictures shared in as a ".tmp" reach the other phone as pictures

The owner's report: a screenshot sent to an iPhone showed "Not Delivered", and the iPhone got a ".tmp"
file to download that never opened. A screenshot shared into LightDecoder from another app can come
as a temporary file ("share_123.tmp") with no type, or as "any data". `SharedContent.copyIn` kept
that name (".tmp" is no known extension and there was no type to add one from), the app's provider
then called it application/octet-stream, and `DirectLink.sendMedia` sent it so: UTI `public.data`,
named ".tmp". The Google Messages and WhatsApp outboxes had the same gap for a picture small enough
for `AttachmentPrep` to leave alone.

- `chat/AttachmentType.settle(file, mime, name)`: reads the first 64 bytes. A JPEG, PNG, GIF, WebP,
  HEIC/HEICS, AVIF, MP4/MOV/3GP or PDF with no type, a wildcard or "any data" is sent with its real
  type; a still picture labelled as another (a PNG called image/jpeg) is relabelled; the name gets
  the type's extension when its own stands for another type or there is none
  ("share_123.tmp" -> "share_123.jpg"). Anything else keeps what it came with. Never throws.
- Used by `DirectLink.sendMedia` (iMessage, before the local copy is stored, so a retry keeps it),
  `Outbox.enqueueMedia` (Google Messages; logged "Attachment relabelled by its content") and
  `WaOutbox.enqueueMedia`, before `AttachmentPrep`.
- Tests: AttachmentTypeTest (six), DirectAttachmentsTest `aScreenshotSharedAsATmpFileGoesToTheIPhoneAsTheJpegItIs`.
- Not tried on a phone. Next full update from the 0.5.74 line: **0.5.76 / versionCode 99** (100 since 0.5.73.14).

## 0.5.73.12 (versionCode 97) - voice recording log in the problem report

To tell whether the Fold (Samsung's audio policy) gives LightDecoder the microphone during another
app's call: `media/VoiceLog` (voice-log.txt, 80 lines) and a "== Voice messages ==" section of the
problem report (phone build, the audio mode now, the during-calls switch, recordings going on).
`MediaVoiceRecorder` logs each recording: its input and the situation at start; each change Android
reports (`isClientSilenced`, the input device); at the end its length, the loudest level
(`getMaxAmplitude` every 250 ms) and the share of checks that heard sound; "ALL SILENCE" when the
loudest is 0. Start failures by exception class. Nothing of what was said.
Next full update from the 0.5.74 line: **0.5.76 / versionCode 98**.
Known flaky under the full suite (passes alone): FaceTimeCallsTest
`theCameraPausesWhileNoCallScreenIsInSightAndComesBackWithIt` (a count of camera starts is one higher
under load), RelayLimitsTest `theLastSettingsAreKeptSeededBeforeConnectingAndOpenTheSendGate`.

## 0.5.73.11 (versionCode 96) - voice messages play on in the background; record one during a Teams call

- **Background playback.** `VoicePlayer.shared` (one for the app) instead of one per thread screen;
  `ThreadActivity` no longer pauses on stop nor releases on a switch or destroy. `VoicePlaybackService`
  (foreground, `mediaPlayback`): a MediaStyle notice ("Voice message from …", Pause/Play, Stop; the
  lock screen's and a headset's buttons through a `MediaSession`), started on play
  (`VoicePlaybackService.start`); it ends when the player is released or the message ends; paused,
  the notice stays (not foreground). Pauses on audio focus loss (a call) and on headphones out.
- **Recording during another app's call** (owner: record their own voice for a voice message while in
  a Teams meeting, mic muted there; not the call). Android silences ordinary apps' capture while a
  call has MODE_IN_COMMUNICATION/IN_CALL; AOSP `AudioPolicyService::updateUidStates_l` allows an
  accessibility-service uid that is on TOP with source VOICE_RECOGNITION. `media/CallMic` +
  `MicAccessService` (an accessibility service that asks for no events and reads nothing; the user
  turns it on once: "LightDecoder: record voice messages during calls"). During a call the recorder
  uses VOICE_RECOGNITION (the microphone only); not turned on, the record button explains and opens
  Accessibility (Android 13+: "Allow restricted settings" for a sideloaded app). `MediaVoiceRecorder`
  reports `isClientSilenced` (API 29+) and the screen says so. **Not tried on the Fold:** Samsung may
  change the audio policy.
- Tests: VoiceAndPicturesTest (two new).
- Next full update from the 0.5.74 line: **0.5.76 / versionCode 97**.

## 0.5.73.10 (versionCode 95) - hotfix: the phone's copies of this chat's messages were dropped

The report on 0.5.73.9: the seeded sends worked (all eight SENT, the phone said OUTGOING_DELIVERED),
but every local copy stayed "sending", and "Phone's copy … arrived" was logged for each status while
the local copy was still there: the archive dropped each of the phone's copies (`writeMessage`
returns SKIPPED for a message with no id or no conversation id, before the local copy is replaced).
The likeliest reading: this chat's messages come from the phone without their conversation id;
that would also be why the person's replies never showed.

- `RelayManager.withConversation`: a message without a conversation id is kept in the one its local
  copy is in, else in the one-to-one conversation of its sender (`ArchiveRepository.oneToOneWith`);
  one of the user's without an id of its own marks its local copy sent (SYNCED, outbox entry gone).
  Each case is logged (which one), and a write that throws is logged by exception class.
- Test: ReplacedConversationTest `messagesThatComeWithoutTheirConversation…`.
- Next full update from the 0.5.74 line: **0.5.76 / versionCode 96**.

## 0.5.73.9 (versionCode 94) - hotfix: send in a conversation the phone will not hand over

The report on 0.5.73.8 said what the phone answers: GetConversation for the chat comes back with no
conversation ("conversation not found"), and GetOrCreateConversation by the person's number comes
back **status SUCCESS with no conversation** (upstream mautrix-gmessages knows this case:
`ErrNoConversationInResponse`). No other conversation for the person was listed. So the chat was not
replaced: the phone just no longer hands it to a web client (since the RCS/SMS switch of Nov 30),
and our bridge's cache, which used to have it from the conversation list, no longer does.

- Go `SeedConversation({"id","type","defaultOutgoingId"})`: puts a minimal conversation (id, the
  user's participant, RCS/SMS, send mode auto) in the bridge's cache, never over one from the phone;
  the SIM comes from the seeded settings as for any send. Test: `TestSeedConversation…`.
- `RelayBridge.seedConversation`; `RelayManager.reseed` gives the archive's copy (`default_outgoing_id`,
  `is_rcs`); `Outbox.fail` on `not_found`: first `relocate`, then `reseeded` (once per message:
  `reseededKeys`), the send goes again in the same conversation. A second `not_found` is final.
- Not tried on the phone: if the phone also refuses the send itself, the report will say so.
- Next full update from the 0.5.74 line: **0.5.76 / versionCode 95**.

## 0.5.73.8 (versionCode 93) - hotfix: the replaced conversation found among the listed ones

The owner's report on 0.5.73.7: `relocate` ran (on connecting and on each send) but the phone
answered its `getOrCreateConversation` with `not_found` as well, so nothing moved.

- `RelayManager.relocate` now looks first among the conversations the phone listed (one-to-one, not
  deleted, the same person by `IMessageAddress.key`/`sameKey` of number or formatted number), the
  newest; only without one is the phone asked, by the E.164 number first, then each stored spelling.
- The bridge's own words for a `not_found` (fixed texts: "conversation not found", "the phone
  returned no conversation (status …)", "http 404") are in the activity log now ("The phone said:"),
  for the next report.
- `relocateLost` waits only for the link to be online (not the send gate), so it is not skipped.
- Next full update from the 0.5.74 line: **0.5.76 / versionCode 94**.

## 0.5.73.7 (versionCode 92) - hotfix: texts to a conversation Google Messages replaced

The owner's report (Dec 1): texts to an Android contact failed, and their replies did not show.
The problem report: link CONNECTED, iMessage fine; every Messages send since Nov 30 10:26 FAILED
with `not_found`, right after the phone's copy of a message with status
`TOMBSTONE_ONE_ON_ONE_SMS_CREATED` (Nov 30 08:37). Google Messages had started a new one-to-one
conversation for the person (RCS <-> SMS); the old conversation id answers "conversation not
found" (gmbridge `fetchConversation`), and the Outbox failed every send there for good.

- `Outbox.fail`: a send failing `not_found` asks `relocate` once (`RelayManager.relocate`): a
  one-to-one conversation's person is looked up by number (`getOrCreateConversation`, as a new
  conversation is), and if the phone has another conversation for them,
  `ArchiveRepository.moveConversation` moves the old one's messages, queued sends (with their local
  copies), search entries, pinned and muted into it and deletes the old row. The send goes again
  there (same tmpId). Groups are never looked up this way (it could start another group).
- `RelayPrefs.noteMoved/movedTo`: the thread screen (and anything opening the old id) redirects to
  the new conversation (`ThreadActivity` `moveTo`); `IMessageLinks.conversationMoved` keeps a hand
  link of an iMessage chat.
- `relocateLost`: once per connection, sends already FAILED `not_found` (the owner's six) have
  their conversation looked up and moved; they stay FAILED for the user's Retry.
- Tests: ReplacedConversationTest (four).
- The next full update from the 0.5.74 line is **0.5.76 / versionCode 93**.

## 0.5.73.6 (versionCode 91) - hotfix: iMessage attachments up to 2000 MB

- `DirectMedia.MAX_SEND_BYTES` (and so `MAX_DOWNLOAD_BYTES`) 100 MB -> 2000 MB. Apple publishes no
  limit; 100 MB is the usual report, iPhones are reported to send up to about 2 GB. The library
  uploads by path in pieces (`uploadMmcsAttachment`), downloads stream to a file. **Not tried with a
  real large file**: if Apple's servers refuse one, the send fails with the library's error.
- Send and download time limits grow with the file (`DirectMedia.transferMs`: base + size at
  200 KB/s), so a large upload is not reported failed while it still moves.
- Files shared in or from the keyboard (`SharedContent.MAX_BYTES`) follow the same cap. Google
  Messages keeps its own 100 MB (`Outbox.MAX_ATTACHMENT_BYTES`); Back up chats still leaves out files
  over 100 MB (`ChatBackup.MAX_MEDIA_FILE_BYTES`, unchanged at the owner's word).
- Tests: FileProvider keeps an authority's folders for the whole test run, so a copy made in a later
  test's temporary folder was refused (`copyIn` gave nothing): SharedContentTest and
  VoiceAndPicturesTest forget them first. That was the keyboard-GIF test's full-run failure.
- The next full update from the 0.5.74 line is **0.5.76 / versionCode 92**.

## 0.5.73.5 (versionCode 90) - hotfix: GIFs from the keyboard, GIFs play in chats

Built on 0.5.73.4 (not on the 0.5.74 line). Backups unchanged (the owner: "leave backup as is";
a daily automatic backup was started and dropped at their word).

- **GIFs from the keyboard.** The composer did not accept rich content, so Gboard's / Samsung
  Keyboard's GIF search and stickers could not be used ("this app doesn't support GIF insertion").
  `ThreadActivity.receiveContent` (`ViewCompat.setOnReceiveContentListener`, image/* and video/*)
  copies each item at once (`SharedContent.copyIn`, with the clip's type as `mimeHint`, since the
  keyboard's uri may not say its own) and attaches the copy; text goes on as usual. Sent as the
  file it is: a GIF stays `image/gif` (`com.compuserve.gif` on iMessage; `AttachmentPrep` leaves GIFs alone).
- **GIFs play in their bubbles** (Android 9+). `MediaLoader` keeps the bytes of GIFs it showed
  (`gifs`, 24 MB; GIFs over 12 MB stay still) and plays them with `AnimatedImageDrawable`
  (`animatedDrawable`, no larger than the bubble); `MediaImageView.showAnimated`, stopped off screen.
  The full-screen viewer still shows the first frame.
- Tests: VoiceAndPicturesTest (keyboard GIF sent as .gif). Not tried on a phone.
- The next full update from the 0.5.74 line is **0.5.76 / versionCode 91**.

## 0.5.73.4 (versionCode 89) - hotfix: small call window resize, own picture while a call rings

Built on 0.5.73.3 (not on the 0.5.74 line). Nothing of the archives or settings is touched.

- **Small call window pulled larger or smaller.** `layoutSmallWindow()` gave the two halves fixed
  pixel widths from the window's width when it opened; resized, black stood beside them. The halves
  are now measured again whenever the window's size changes (`windowResized`, a layout listener on
  the root), each picture is fitted again, and the other side's picture always fills its half in
  the small window (`SMALL_WINDOW_FILL`; the full screen's zoom and fit/fill choice are left alone).
  The user's own picture also covers the part the rest of the screen keeps clear of (negative
  margins of `content`'s padding; `content` no longer clips to its padding).
- **Own picture while a placed video call rings (as an iPhone shows it).** `CallCamera.startPreview`
  (`FaceTimeCamera.open` with no encoder: one session into the call screen's view, TEMPLATE_PREVIEW).
  `FaceTimeCalls.startCallingPreview()` starts it for a video call placed here with the camera while
  it is RINGING_OUT/CONNECTING, only with the camera permission, a call screen in sight and the
  view's Surface; `Media.callingPreview` says it runs. Nothing is encoded or sent before the join.
  Joined, `startCamera()` starts the camera again with the library's encoder (a short freeze);
  unanswered, hung up or the screen out of sight, `stopCamera` stops it. The screen lays
  `previewCard` over all of it under the name and buttons (`translationZ` -1, a light dim), and
  back into its corner once the call is ACTIVE.
- Not tried on a phone. Tests: FaceTimeCallsTest (two new), FaceTimeCallScreenTest (three new).
- The next full update from the 0.5.74 line is **0.5.76 / versionCode 90**.

## 0.5.73.3 (versionCode 88) - hotfix: call waiting, small call window, Fold layout, camera restart, poll question
- Still on `hotfix-0.5.73.1` (the owner: "don't build off 5.74"). Next full update from the 0.5.74 line:
  **0.5.76 / 90** (after 0.5.73.4). **Not run on a phone.** No archive schema change (still what 0.5.73 has): an update
  over 0.5.73.x keeps every chat; nothing in this version deletes or rewrites stored messages.
- **Call waiting.** `CallRules.waiting`: a ring while a call is ACTIVE no longer becomes a missed call.
  It is screened as any ring (`LookupCaller`), then offered (`Effect.ShowWaiting`: the ringing notice,
  and a bar on the call screen with "End & Accept" / Decline; `FaceTimeCalls.waiting`). `Input.Answer`
  for it ends the call there is and joins this one in the same step (the state is never null in
  between); declined, timed out or given up it is logged as any ring; if the call there is ends first,
  it becomes the ringing call. One waits at a time. `FaceTimeCalls.startNative` now frees the view
  for the new call (`CallSurfaces.newCall`): the last call's stream stayed its owner.
- **Small window** (`FaceTimeCallActivity`, picture-in-picture, in this line too now): Home, Back or
  the minimize button during a call with a picture; both pictures side by side (9:8), one alone 9:16;
  End in the window. `supportsPictureInPicture` on the activity.
- **Unfolded Fold**: `VideoFit.FILL_LIMIT` 1.4 -> 2.0, so an upright picture fills the near-square
  screen (top and bottom cut), as the owner's Messenger screenshot; double tap still switches to whole.
- **Camera off, then on: the other side got no picture.** A camera start that failed late (the encoder
  from before the camera was turned off) turned the stream off after the library's new encoder had
  already started the camera. Now a start's word only counts while it is the latest (`cameraStarts`),
  and a failure with the encoder from before waits `ENCODER_WAIT_MS` for the library's next one.
  Inferred from the code, not reproduced.
- **A poll's question never showed on iPhones**: Apple's polls have no question (what a poll is about
  is a message sent with it). `sendPoll` now also sends the question as a text right after the card.
- **Backgrounds**: versions are times, so they survive a reinstall; what was missing is the backup.
  `ChatBackup` now holds `imessage/backgrounds` (as `media/imessage-backgrounds/`) and restores it;
  a backup without it leaves the ones on the phone alone.

## 0.5.73.2 (versionCode 87) - hotfix: iMessage history, FaceTime picture shape, polls, Add People
- On branch `hotfix-0.5.73.1` (0.5.73.1 + this), not the 0.5.74 line (whose start-up crash on the owner's
  Fold 7 is still not found). **Not run on a phone.**
- **"We are losing old iMessage texts"** was the thread screen, not the archive. A Messages conversation
  shows the person's iMessage chats in it (`BlueBubblesLinks`); the window was cut from the conversation's
  own rows and the iMessages laid over it, at most `windowSize` of them, and `windowSize` followed the
  own rows only. With 4 texts and 230 iMessages the screen stopped at 104 rows under "Start of the
  conversation" (measured on 0.5.73.1 with the new test). Now `ui/chat/ThreadWindow` cuts the window from
  both archives together; `windowSize` counts everything shown; the phone is asked for older texts
  only once the window reaches the oldest stored one, one page per scroll (`grewForPhone`); "Start of
  the conversation" shows only when the archives have nothing older (`archivesShown`); a jump target
  (search hit) is looked for among the iMessages too and survives the redirect of an iMessage chat
  into its Messages conversation. Tests: `ThreadWindowTest`,
  `BlueBubblesScreenTest.everyOldIMessageCanBeScrolledBackToInAConversationWithFewTexts`.
- **FaceTime picture pulled wide ("fun house") on the Fold 7.** 0.5.73 laid the picture out by the
  rotation the library *said*, default "not turned". OpenBubbles (decompiled, `VideoRotation.DEFAULT = 0`,
  `rotations[stream] ?: 0`) takes a rotation never said as a quarter turn, and never turns a tile: the
  decoder turns the frames (`rotation-degrees`). So for an iPhone held upright with no rotation said,
  the upright frames were given a 16:9 box. Also `videoSize`/`streamRotation` were dropped unless that
  stream already owned the view. Now: `CallSurfaces` keeps size and rotation per stream and hands them
  over at `buildSurface`; `Media.remoteRotation` starts as `ROTATION_UNKNOWN` (shown as a quarter turn);
  the call screen reads every frame's SurfaceTexture transform (`VideoFit.textureTurn`) and
  `VideoFit.shape` goes by that: a quarter turn there swaps the sides whatever was said; the view turns
  the picture itself only when a rotation was said and the frames are not turned. Each change of the
  layout is one line in the iMessage log (`pictureLine`: decoded size, rotation said or not, how the
  frames come, shape shown, view size): **if it still looks wrong, that line says why.** Tests:
  `VideoFitTest`, `FaceTimeCallsTest`. The 0.5.74 line's `FittedVideo` needs the same (see its section).
- **Polls the user made** (Apple's Messages has neither): "Edit Poll" on the card > "Remove a choice"
  (`DirectLink.removePollChoice`: the card sent again without it, count + 1, at least two stay) and
  "Lock choices" (`setPollLocked`, kept in `IMessageExtra.pollLocked` on this phone only, nothing sent:
  the wire format is untouched). Locked: no "Add Choice" here; someone else's added choice is not
  taken, its card still counts as the poll's (votes sent to it), and the poll is sent again as it is
  (`reassertPoll`: after 4 s, once for several, at most 3 times in 10 minutes per poll). Where this
  app shows a poll, a card from the poll's maker (the sender of its first card) may take choices off
  (`Polls.merged(byMaker)`). **Unknown: what an iPhone shows for a poll card sent again with fewer
  choices** (latest card wins, as OpenBubbles shows it, or a merge). Tests: `PollsTest`,
  `DirectContentTest`, `MessageContentScreenTest`.
- **Add people to a group already started**: it existed only behind a tap on the group's name
  (details > Add Member). Now also "Add People" and "Details" in the chat's menu. And a real fault:
  member and photo changes carry the group's version (Apple's "pv"); only changes carry it, the kept
  versions do not survive a reinstall, and an unknown one went as 0 (OpenBubbles' way), which in any
  group that ever changed is a change long past. Now 0 only for a group made here
  (`GroupVersions.noteNew`), else `UNKNOWN_FIRST` (500). Inferred from how versions work, not tried
  against iPhones. Tests: `DirectGroupsTest`, `GroupPhotosTest`.

## 0.5.73.1 (versionCode 86) - hotfix: Back up chats / Restore chats
- Made on branch `hotfix-0.5.73.1` from release 0.5.73 (a41c75c), not from the 0.5.74 line. The owner
  uninstalled the app and lost every chat: Android/Samsung backup stays off on purpose
  (`allowBackup=false`, `data_extraction_rules.xml` unchanged), so this adds the user's own encrypted
  backup to a file they pick. (0.5.74 / 85 was a build already sent; see 0.5.73.2 for the next number.)
- Menu items "Back up chats" / "Restore chats" in the sticker inbox's and the conversation list's
  overflow menus open `ui/backup/BackupActivity` (FLAG_SECURE, passphrase twice, min 8 characters,
  strength hint only, no autofill, not kept in saved state, char arrays wiped). One line on the
  iMessage screen points to it. Nothing runs at app start.
- `backup/ChatBackup`: every service's archive (`relay-`, `whatsapp-`, `gmail-`, `imessage-archive.db`)
  copied under a new write gate in `ArchiveRepository` (`snapshotTo`: db + -wal while no write runs,
  then folded into one file in a cache work folder), plus the files rows point to in each archive's
  own media/outbox folders (100 MB per file cap, count reported). Queued sends come back as FAILED (a
  restore never sends by itself); the `connection_health` row (paired account) is deleted with
  secure_delete. Not in it: any session/cookie/pairing, iMessage registration and library state,
  Keystore material, passwords, the Messenger notification inbox, reaction/read-time side tables,
  iMessage group photos and chat backgrounds.
- `backup/BackupCipher`: "LDBK" v1, PBKDF2-HMAC-SHA256 (310000 iterations, 16-byte salt, both in the
  header), AES-256-GCM in 1 MiB chunks, nonce = 8-byte random prefix + chunk counter, header + index +
  final flag in the AAD. ZIP inside: manifest.json (first), db/<archive>, media/<folder>/<file>.
- Restore: decrypt and check everything in a cache work folder first (all chunks, entry names and
  sizes, integrity_check, schema not newer than `ArchiveDb.VERSION`; older ones upgrade on open), file
  paths re-pointed at this phone's folders; then `ArchiveRepository.closeAllForRestore` holds every
  archive read/write, files are swapped by rename (undone on failure), and the app restarts
  (`backup/AppRestart`, with a 30 s fallback). iMessage must be registered again.
- After review: the backup copy is scrubbed of what was deleted on the phone (FTS optimize, every
  table copied out and back with the same rowids under secure_delete, free pages zeroed; no VACUUM);
  unsent bubbles come back `failed` (Retry); `withMediaFileLock` takes the archive gates before its
  monitor (fixed a lock-order deadlock with a backup) and `snapshotTo` waits cancellably; one backup
  or restore per process (BUSY); restore deletes only archives the manifest does not list; it stops
  before filling the phone (NO_SPACE, 200 MB margin); a swap cut off by the process dying is put
  back by the next restore (`chat-restore-pending` marker in filesDir, nothing at app start);
  BackupActivity survives fold/theme/font changes and any new instance shows the restart dialog.
- **Not run on a phone.** Tests: `BackupCipherTest`, `ChatBackupTest`.

## 0.5.73 (versionCode 84) - hotfix: FaceTime video stretched, no zoom (Galaxy Z Fold 7)
- Made on branch `ccr-1d2709f2-vu6cl9` from `ccr-ffe9dbd4-xu00fq-isolated` at 0.5.72, apart from the
  session working there; merge it into that line.
- **Cause:** the other side's picture was never turned by its stream rotation (the library's
  `setStreamRotation`: 0 = 90° clockwise, 1 = 270°, 2 = 180°, 3 = none, the same scheme
  `CallOrientation.forCamera` sends) — only its width and height were swapped and scaled, so an
  iPhone held upright came out on its side and squeezed. Fill-or-fit was decided by "both upright"
  alone, so on the Fold's near-square inner screen a 9:16 picture was cut to a sliver.
- **Fix:** `ui/imessage/VideoFit` undoes the TextureView's stretch, turns, then fills (shapes within
  1.4x) or fits, then the user's zoom/pan. If the decoder already turns the picture (its
  SurfaceTexture transform shows a turn, checked once per stream), it is not turned again.
  Pinch to zoom (up to 4x), drag to pan (stops at the edge), double tap switches filled/whole.
- Own camera: the preview and the orientation sent to the library now use the camera's real
  `SENSOR_ORIENTATION` (`FaceTimeCamera.sensorOrientationOf`, `CallCamera.sensorOrientation`);
  usual phones (90 back / 270 front) give exactly OpenBubbles' old table.
- **Not run on a phone.** If the other side's picture is upside down when they hold the phone
  upright, swap 0 and 1 in `VideoFit.degreesForStream`. Tests: `VideoFitTest`, `NativeCallTest`.
  Next version: 0.5.74 / 85.

## 0.5.72 (versionCode 83) - FaceTime audio and video calls (one-to-one)
- Owner asked for FaceTime. The bundled library has the signalling and the media engine; guide kept in
  the session scratchpad (facetime-host.md). JNI contract class
  `com.localob.messaging.app.facetime.FaceTimeInCallService` (11 natives, 8 callbacks, `isVideo`; keep
  rule in proguard-rules.pro; `FaceTimeContractTest`). Everything FaceTime runs in ":imessage":
  `imessage/facetime/` (CallRules, NativeCall, FaceTimeCalls, FaceTimeCallService, FaceTimeCamera,
  FaceTimeAudioRoute, FaceTimeNotices, RingLimiter, EventRate, CallRecovery, SessionSwap) and
  `ui/imessage/FaceTimeCallActivity`. Main process: FT_CAPABLE=19, CALLER=20, "call"/"note" updates,
  call rows `ftcall:<guid>`, buttons in ThreadActivity/ChatDetailsActivity, MissedCallLimits.
  Settings: FaceTime (on), Silence unknown FaceTime callers (off).
- Security audit of it, all fixed: caller identity only from the authenticated JoinEvent handle (never
  the member list), full session-list lookup, global ring/notice caps, camera paused when the screen
  is hidden, no placing calls on a locked phone, notice kept until the native join returns.
- **Never run on a phone or against an iPhone.** First thing to check if an iPhone's call does not
  ring: the note "ring from someone who is not in the call" (CallRules.ring members check) in the
  iMessage log; relax that check if real calls hit it. Not built: group calls, links, screen share,
  picture-in-picture, Telecom.
- Unit tests: 1574 (4 skipped: gated screenshots), all passing. (0.5.73 / 84 was then taken by the hotfix above.)

## 0.5.71 (versionCode 82) - security audit and fixes; missing iPhone features
- 0.5.70's composer swipe was removed again (5011c63): apps switch only by swiping the middle of the
  conversation list (0.5.69); inside a chat no swipe switches apps.
- Three security audits (reports were kept in the session scratchpad) and three fix batches:
  - 9517fdf: chat-background poster caps + Kotlin zip pre-check (PosterArchive), Throwable-safe
    consumer + per-event death counter (EventAttempts); edits/unsends author-only within Apple's
    windows; tapbacks/receipts members-only; full E.164 address comparison (CallingCodes, SIM/network
    region); group membership only via membership events from members; background/version bounds;
    reused GUIDs dropped; unverified events never the user's; sender times clamped; download caps.
  - 7b01ee8: imported libraries must match pins (hash re-checked before load; no unpinned v7a/x86_64
    heifdec, which the bridge needs); OpenBubbles trusted only with its Play signing cert
    54:33:6B:2F:...:1D:A2 (AppSigning; alpha/beta debug-only; no linking by name alone);
    ExternalUris (userId@ / %40 authority bypasses); CAF caps; HMAC chat tags + Redact; RelayHost
    https-only; DirectIpc uid check + DirectPaths; Discord allowContentAccess=false; .gitignore.
  - bf3d6fd: sticker/group-photo fetches only after main-process acceptance with caps and Apple
    MMCS host allowlist (https, *.icloud.com / *.icloud-content.com / *.apple.com; unverified
    against real Apple hosts: automatic fetches fail closed otherwise); bounded group versions;
    unverified extension events dropped; poll changes append-only; mention bypass only in groups;
    LinkPreviews connect-time local refusal, embedded IPv4 checks, deadline, og:url same-site.
- iPhone features (gap analysis kept in scratchpad; Apple-Account-only features not possible):
  - Batch 1: ChatDetailsActivity (rename, group photo, add/remove/leave, Hide Alerts, per-chat read
    receipts), DirectWire RENAME=13 MEMBERS=14 GROUP_PHOTO=15, GroupPhotos/GroupVersions, contact
    photos from Google Messages thumbnails (ContactPhotos, AvatarPhotos).
  - Batch 2: Mentions (+ "Notify me when mentioned"), LinkPreviews for sent links (+ "Link previews"
    setting) and pictures in received previews, sticker tapbacks/placed stickers, iOS 26 Polls.
  - Batch 3: TimeReveal (swipe left shows times; reply is right-swipe in iPhone-style chats), edit
    history, Not Delivered sheet (Try Again / Send as Text Message / Delete), Pin and Mark as
    Unread (MARK_UNREAD=16), MergedChats, Report Junk (REPORT_JUNK=17), PeerCacheInvalidate
    (PEERS=18), typer avatar in groups. Skipped: catch-up arrow (no per-message read state).
- None of the new Apple requests (group changes, mentions, link metadata, polls, MarkUnread, junk
  reports, peer invalidation) has been seen against a real iPhone yet.
- Known flaky tests (timing races in untouched relay tests): RelayLimitsTest
  aConversationThePhoneDeletesCanBeRestoredOrPurgedHere / theLastSettingsAreKeptSeeded...
- Unit tests: 1399 (3 skipped: gated screenshot tests), all passing.

## 0.5.70 (versionCode 81) - swipe over a chat's composer switches apps (removed in 0.5.71)
- In ThreadActivity a sideways swipe starting over the composer, reply bar or attachment bar opens
  the list with `ConversationsActivity.EXTRA_APP_STEP` (+/-1), which runs the top switcher's
  `go(step)`; the message list keeps swipe-to-reply. Off during selection/action modes and recording.
  Dragging the cursor sideways in the field now switches apps instead (Android 11+ behaviour lost).
- Unit tests: 1159 (1 skipped), all passing.

## 0.5.69 (versionCode 80) - quiet iMessage status notice; swipe anywhere to switch apps
- The ":imessage" service notice moved to channel `imessage_service_quiet` (MIN, no badge, silent,
  own group, no timestamp, re-posted only on text change; old `imessage_status` deleted) in
  `ServiceNotice.kt`; "iMessage is on / Running in the background". The "4" was most likely Android
  bundling ungrouped notifications. Setup screen button opens the channel settings to hide it.
- `AppSwipe.kt`: a horizontal swipe anywhere on the conversation list switches apps through the same
  `ServiceTabStrip.Refresh.go(step)` as the top swipe; ignores edges, top bar, sideways scrollers,
  snackbars, open search. Not in threads.
- Unit tests: 1149 (1 skipped), all passing. Not yet seen on the owner's Samsung.

## 0.5.68 (versionCode 79) - videos play; share goes to a ready draft; share list matches the inbox
- Videos showed "not available" on phones: VideoPlayerActivity compared a canonical file path with the
  non-canonical dataDir (/data/user/0 symlink). `ownFile()` canonicalizes both sides.
- Share: the "Send to..." list uses the inbox's fold-in (`InboxLists`, shared with ConversationsActivity),
  refreshes live; picking a conversation opens the thread with text and all files in the composer
  (nothing sent). Direct Share shortcuts for the 8 newest inbox conversations (`ShareShortcuts`).
  ViewerActivity no longer has an ACTION_SEND filter (one LightDecoder entry in the share sheet).
- Owner chose to keep iPhone behaviour: media-only messages have no bubble.
- Unit tests: 1138 (1 skipped), all passing.

## 0.5.67 (versionCode 78) - full emoji list scrolls when reacting
- The reaction emoji picker's BottomSheet took vertical drags (its nested-scroll child was the
  category row), so the list could not scroll. `behavior.isDraggable = false`; Back or outside tap
  closes. Unit tests: 1130 (1 skipped), all passing.

## 0.5.66 (versionCode 77) - answered message shown by default; real blur behind the thread view
- Owner: show the message being replied to in the default view too. Every reply has a faded copy of
  what it answers (tap opens the thread); no lines unless "Show reply threads in the chat" is on.
  The "Reply" marker is gone.
- Thread view: RenderEffect blur on ThreadActivity's root (Android 12+), lighter veil (55% white /
  45% black); Android 8-11 get a 1/8-size snapshot blurred in software (`Blur.kt`). Owner's phone is
  Android 12+. Not yet seen on a device. Unit tests: 1130 (1 skipped), all passing.
 

## 0.5.65 (versionCode 76) - reply threads open on tap, clean chat by default
- Owner: the chain should show when a reply is pressed, not by default. Default now: plain bubbles, a
  small "Reply" marker under replies, "N Replies" under originals; tapping a threaded text bubble or a
  marker opens `ReplyThreadPanel` (precedence in MessagesAdapter: failed, ink reveal, app card, text
  effect replay, thread; media bubbles open the thread only from the marker). Setting "Show reply
  threads in the chat" (off; file flag `imessage/reply-threads-in-chat`) restores the 0.5.64 faded
  copies and lines.
- Unit tests: 1127 (1 skipped: screenshots), all passing.

## 0.5.64 (versionCode 75) - iPhone-style inline replies and reply threads
- In iPhone-style chats: faded copy of the answered message above a reply, connector lines
  (`ReplyLines` ItemDecoration), "N Replies" under the original, and a blurred thread panel
  (`ReplyThreadPanel`) with the root and every reply; panel and swipe replies target the thread root
  (as OpenBubbles, threadOriginatorGuid). Pure model in `ReplyThreads`. Not yet seen on a device.
- Unit tests: 1121 (1 skipped: screenshots), all passing.

## 0.5.63 (versionCode 74) - iPhone-style iMessage chats
- Owner asked for an iPhone-like thread in iMessage chats. `ui/chat/PhoneStyle.kt` (pure rules + tail
  and typing-dot views): blue/green/grey bubbles with tails and runs, centred time headers, tapback
  pills on the bubble corner, centred avatar header, "+" / pill / round send composer, typing dots,
  group names and initials. Applies with the library set up in iMessage threads and Messages threads
  that have a companion iMessage chat; setting "iPhone-style chats" (on by default, file flag in
  DirectPrefs) on the iMessage screen. Other threads are unchanged.
- Preview PNGs: `./gradlew :app:testDebugUnitTest --tests 'com.lightdecoder.ui.PhoneStyleScreenTest'
  -Dlightdecoder.uiShots=<folder>`. Not yet seen on a device. Unit tests: 1106 (1 skipped: the
  screenshot test), all passing.

## 0.5.62 (versionCode 73) - stock chat backgrounds
- Owner asked for Messenger-like stock backgrounds plus iPhone's own. Picker (`BackgroundPicker`) with
  Colors (12 palettes sent as TranscriptGradient, rendered natively by iPhones), Dynamic (Aurora,
  TranscriptDynamic "aurora_1", the only identifier confirmed in rustpush), Themes (10 original Canvas
  designs in `BackgroundThemes`, sent as photo posters), Your photos; preview with Set/Cancel.
- Incoming gradient/dynamic backgrounds are now shown (own renderers in `BackgroundArt`), not removed;
  unknown dynamic identifiers are logged to IMessageLog. Not yet verified with a real iPhone.
- Unit tests: 1089, all passing.

## 0.5.61 (versionCode 72) - text effects and formatting, chat backgrounds, Send Later
- iOS 18 text effects (Big, Small, Shake, Nod, Explode, Ripple, Bloom, Jitter) and bold/italic/underline/
  strikethrough both ways: `TextRuns` (extra.runs per part), `TextFormatting`, `TextEffectView`;
  composer selection menu and the effect sheet's Text tab in iMessage chats.
- Chat backgrounds: incoming `SetTranscriptBackground` (photo posters decoded, dynamic/gradient = removed)
  in `IncomingBackgrounds`, stored by `ChatBackgrounds` (files + index.json), shown behind the thread
  with a scrim; outgoing via thread menu "Background" (`BackgroundPosters.photoPoster`, packed,
  uploaded through `uploadMmcsAttachment`, DirectWire.BACKGROUND=11). New dependency
  androidx.heifwriter 1.0.0 (Apache-2.0). **Outgoing poster not yet seen accepted by an iPhone.**
- Send Later: `ScheduleMode` queued on Apple's side; "Send Later ·" label, Cancel (Unschedule,
  DirectWire.UNSCHEDULE=12) and Send Now.
- Unit tests: 1080, all passing.

## 0.5.60 (versionCode 71) - effects play on screen
- Owner asked for sent effects to show on their own screen too. `ui/chat/EffectPlayer.kt` animates the
  bubble (Slam, Loud, Gentle) and `EffectOverlayView` draws screen effects (original drawing, no Apple
  assets). Plays once after sending, once for a new or newest-unread incoming effect (played ids kept
  in `effect_plays`, last 500), and on "· Replay" next to the caption; skipped when system animations
  are off. Not yet watched on a device. Unit tests: 1032, all passing.

## 0.5.59 (versionCode 70) - iPhone-style effects sheet; Games sheet diagnosable
- Owner's 0.5.58 test: the Games sheet showed blank with OpenPigeon installed (cause unknown, no logcat);
  OpenPigeon's own launcher says "OpenBubbles not installed" (it only checks for com.openbubbles.messaging;
  its extension service accepts any host). Holding Send now opens `EffectSheet` (Bubble / Screen tabs,
  preview, send arrow); in a non-iMessage chat it says "Effects are for iMessage chats."
- `MadridHost.Picker`: spinner, error panel with Try again (8 s timeout, null or throwing keyboardOpened,
  failed apply), apply fallbacks, and every step written to `IMessageLog` (in Report a problem).
- Unit tests: 1020, all passing.

## 0.5.58 (versionCode 69; 0.5.58-beta1 was 68) - iPhone-level iMessage, games through OpenPigeon
- Owner asked for native Edit and Unsend (no "in OpenBubbles"), iPhone parity in the Messages tab, full
  integration with the bundled library, and games with iPhone users. Spec and phase reports were kept
  in the session scratchpad; the design summary is in `docs/imessage-openbubbles.md` ("0.5.58").
- Phases (commits): 1 foundations, schema v3, receipts, engine correctness (3d26f62); 2 edit, unsend,
  tapbacks (24f822d); 3 typing, read receipts, footer, no hand-offs (8a539c8); 4 attachments, CAF voice
  (9361921); 5 groups, effects, links, app cards (d21a630); 6 games host (a6b325a); games setting
  (093dc99); final review fixes (3d35a12). Each phase was reviewed adversarially and fixed.
- Owner asked to bundle OpenPigeon: declined (it recreates GamePigeon; Play-only, no redistribution
  licence). Instead: "iMessage games" setting on by default, "Get games" opens its Play page.
- Unit tests: 1015, all passing. **Nothing here has been seen on a real phone with an iPhone yet**; the
  owner has the beta1 checklist. Live views, upload/download progress, AMR-WB, and iCloud history
  import are not built.

## 0.5.57 (versionCode 67) - the ADB pairing step is gone; inline replies through the library
- On the owner's phone the built-in pairing failed ("Could not exchange peer info") while number
  verification worked without it, so `AdbGrant`, `AdbPairService`, their test, the
  `libadb-android` / `spake2-java` submodules, Bouncy Castle, Conscrypt and `conscryptMode=OFF` are
  removed. `SimAuth` is still tried first when the app-op happens to be granted (e.g. by adb from a
  computer); otherwise the SMS step runs, as before 0.5.55.
- Inline replies: `DirectWire.send` carries `replyGuid` + `replyPart` ("0:0:<answered text length>",
  OpenBubbles' `computeWireReplyPart`); `DirectEngine.send` puts them in `NormalMessage`.
  `ThreadActivity` passes the reply target in a Messages conversation's blue send path too, and the
  reply bar no longer says "sent as an iMessage of its own" when `DirectLink.repliesInline(row)`.
  Tests: `DirectWireTest.anInlineReply...`, `DirectLinkTest.anInlineReplyFromAnIphone...`.
  **Not yet seen on a real iPhone.**
- Older history: OpenBubbles keeps its chats private (`allowBackup=false`, no export); only iCloud
  Messages sync through the library (Apple Account sign-in) could bring back what predates the
  install. Not built.
- Next version: 0.5.58 / 68.

## 0.5.56 (versionCode 66) - SIM verification allowed from the phone itself (no Shizuku)
- Owner asked for no Shizuku. `imessage/direct/AdbGrant` is a built-in ADB client for this phone's own
  Wireless debugging (Android 11+): pairs with the six-digit code and runs the one command
  `appops set --uid <pkg> USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER allow`. `AdbPairService` (":imessage",
  foreground) finds the pairing offer by mDNS and takes the code in a notification reply (the offer
  closes when its screen is left); the setup screen also has a code field for split screen.
- Parts: `third_party/libadb-android` 3.1.1 and `third_party/spake2-java` 2.2.1 (pinned submodules,
  compiled in as Java sources; Apache-2.0 and LGPL-3.0), Bouncy Castle 1.81, Conscrypt 2.5.3 (TLS 1.3
  key export for pairing). Shizuku API, its provider and `ShizukuGrant` are removed.
- Tests: `robolectric.properties` has `conscryptMode=OFF` (Conscrypt's Android natives are not on the
  host). `AdbGrantTest`. **Pairing against a real phone is not verified.**
- Next version: 0.5.57 / 67.

## 0.5.55 (versionCode 65) - phone number verified with the SIM ("SMS-less"), as OpenBubbles does first
- On the owner's phone Apple never answered the REG-REQ text (0.5.54 sent it in the right form,
  screenshot). OpenBubbles 2.0.0 tries **SIM verification first** and SMS only as the fallback:
  the carrier's entitlement server (from Apple's carrier bundle) challenges the SIM with EAP-AKA and
  vouches for the number (`getEntitlements` in the library). LightDecoder only had SMS.
- `imessage/direct/EapAka` (RFC 4187, own implementation; key generator checked against RFC 4186's
  vectors, `EapAkaTest`), `SimAuth` (IMSI/IMEI/`getIccAuthentication` for the default SMS SIM,
  `getEntitlements`), `DirectEngine.phoneUser` (SIM first when allowed; SMS when the carrier has
  none, "Carrier does not support ICC auth!", or when not allowed; a silent SMS gateway now says to
  allow the SIM way).
- Android gives the SIM only with the app-op USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER, granted from a
  shell: `ShizukuGrant` ("Use Shizuku" on the setup screen; Shizuku API 13.1.5, MIT; its provider is
  in the ":imessage" process) or `adb shell appops set --uid com.lightdecoder
  USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER allow` (shown, tap to copy).
- SMS path, also fixed since 0.5.53: trailing `;` in REG-REQ, default SMS SIM, send result checked,
  data-SMS replies read, paste fallback.
- **Not verified on a phone**: the SIM handshake against a real carrier, and Shizuku's grant.
  Next version: 0.5.56 / 66.

## 0.5.54 (versionCode 64) - iMessage through OpenBubbles' library, powering Blue Bubbles
Branch `ccr-ffe9dbd4-xu00fq-isolated` = 0.5.53 (`ccr-4fee5e9f-jrrlhu`) + the direct library work.
The owner chose: the library powers Blue Bubbles; the OpenBubbles-app route stays as the fallback;
the library runs in its own ":imessage" process. Everything: `docs/imessage-openbubbles.md`.
- `imessage/direct/`: `DirectEngine` (OpenBubbles 2.0.0's `librust_bridge.so` through uniffi/JNA
  bindings, in ":imessage" only), `DirectService` (foreground, keeps it connected), `DirectIpc` +
  `DirectWire` (the bridge), `DirectLink` + `DirectSinkService` (main process, Blue Bubbles' iMessage
  archive), `DirectKeystore`, `DirectLibrary` (pins; built-in or imported files), `SmsPhoneVerifier`
  + `PhoneRegSms` (phone number by SMS, text or data SMS, or pasted), `ui/imessage/DirectSetupActivity`
  (Messages menu > "iMessage..."). Names differ from Blue Bubbles' `IMessage*` (case-insensitive file systems).
- Once registered (`DirectEngine.isSetUp`): Blue Bubbles is turned on once; `IMessageManager` sends,
  retries and "can reply" through `DirectLink` (`canSend`: one-to-one chats, and groups the library
  made); OpenBubbles' notifications are ignored (no doubles); the light says "direct"; Unsend in a
  thread retracts directly with Apple's answer (`ThreadActivity.unsendDirectly`), older Blue Bubbles
  messages keep the OpenBubbles route; a new iMessage chat is made here (`DirectLink.conversationFor`).
- A person's existing Blue Bubbles chat is reused (`IMessageManager.conversationWith`), so history and
  new messages stay together; new chats are `imsg:<address>`, messages `imsg:<GUID>`.
- Built in: `bundleImessageLibs` packs `~/.lightdecoder/imessage-libs/<abi>/*.so` (pinned in
  `app/imessage-pins.txt`) into the APK. Never commit them (public repo); never publish such an APK.
- Not built: iMessage attachments and tapbacks/edits through the library (Blue Bubbles' ways stay),
  history from before registering. **Not yet tried on a phone end to end.**
- Earlier on this branch (0.5.28/0.5.29, based on the old main 0.5.27): superseded by this; their
  APKs were refused by the phone as a downgrade from 0.5.53.

## Releases and signing
- Latest: **0.4.2** (versionCode 6), signed with the permanent release key (CN=LightDecoder,
  SHA-256 63:b0:da:cf:...:36:9f:d1). The user holds the keystore and its password; it is NOT in the
  repository. To sign a build, set LIGHTDECODER_KEYSTORE / _KEYSTORE_PASSWORD / _KEY_ALIAS
  (alias `lightdecoder`), or ask the user to add the secrets to the GitHub "release" environment.
  Never sign a build for the user with any other key: it would not install as an update.

## 0.4.1 / 0.4.2
- **Picture sends (hotfix):** in SMS/MMS conversations (anything not RCS) pictures are shrunk to at
  most 1600 px and 800 KB before sending (`AttachmentPrep.MMS`); carriers refuse larger MMS and the
  phone then keeps the picture, and every later message to that person, "sending". RCS keeps
  `AttachmentPrep.LARGE` (4096 px / 8 MB). Not verified on a real phone.
- **Sticker maker Fine-tune:** Erase / Keep brushes with adjustable size, two-finger zoom and pan,
  undo per stroke (`ui/sticker/RefineView`, `StickerMaker.Stroke/Edits/cutOut`).

## 0.5.53 (versionCode 63) - back on main: the wrapper is set aside
- The user found the OpenBubbles accessibility wrapper (branch ccr-4fee5e9f-jrrlhu-wrapper, last 0.5.52-wrapper,
  versionCode 62) not working well and asked to go back to main. 0.5.53 is 0.5.49 with only the version raised,
  so it installs over the wrapper builds (Android refuses a lower versionCode without an uninstall, which would
  wipe the archives). The wrapper's accessibility service goes away with it; its rows in the iMessage archive
  (sent "ld:wrap-" rows, "You unsent a message" lines) are ordinary rows and stay readable.
- Unsend, Edit and reactions on iMessages are back to opening OpenBubbles on the chat. The wrapper branch is
  kept as it was, with its notes (0.5.46-wrapper to 0.5.52-wrapper), in case it is picked up again.

## 0.5.49 (versionCode 58) - videos play in LightDecoder
- `ui/chat/VideoPlayerActivity`: a conversation's video plays here, full screen, from its own file as it came
  (iPhone .mov in HEVC or H.264, MP4), with Media3 ExoPlayer + PlayerView (androidx.media3 1.5.1,
  Apache-2.0, covered by the androidx licence rule). Position is kept through rotation (configChanges)
  and a restart (saved state). Only files in the app's own storage are played. `ThreadActivity.onMediaTap`
  sends `video/*` there instead of to another app, for every service.
- iMessage videos get a still for their bubble: Android's thumbnail, else a frame from the file itself
  (`MediaMetadataRetriever`, `IMessageMedia.frameOf`).
- Pictures were already shown from the original file, decoded at the bubble's size, and full resolution and
  zoomable in the gallery (HEIC included).
- versionCode 55–57 were wrapper-branch builds, so main jumps to 58 to install over them.

## 0.5.46 (versionCode 54) - every emoji as a reaction
- Long-press sheet: five quick reactions (👍 ❤️ 😂 😮 😢; the user's own reaction takes the last place
  when it is another emoji), then a white round "+" (`item_quick_reaction_more`). It opens
  `sheet_emoji_picker`: AndroidX `EmojiPickerView` (androidx.emoji2:emoji2-emojipicker 1.5.0), with every
  emoji, categories, recently used and skin tones (long press). Any emoji goes as a reaction to Google
  Messages and WhatsApp (`ThreadActivity.reactionPicked`), and to iMessage through OpenBubbles (the
  wrapper branch does the tapback itself).
- The picker brings Guava (Apache-2.0, added to `bundleLicenses`' Apache list and NOTICE). Its
  annotation-only dependencies (jsr305, checker-qual, j2objc-annotations) are excluded, not shipped.
- versionCode 53 was the wrapper branch's 0.5.45-wrapper. Main continues at 54, so it installs over it.

## 0.5.44 (versionCode 52) - received iMessage pictures in their bubbles
- OpenBubbles' notification carries only a description ("Image", "Attachments: 2 images, 1 movie"), never
  the picture (its payload is title, text, time, guid). `IMessageCapture.attachmentKinds` turns such a line
  into picture or video slots (parts with mime `image/*` / `video/*`, no file).
- `imessage/IMessageMedia` fills them. With OpenBubbles' Settings → Attachments → "Auto-save Attachments" on,
  OpenBubbles saves each received picture and video, as it came (`SaverGallery quality: 100`), to Pictures
  through MediaStore. LightDecoder queries `MediaStore.Files` for `OWNER_PACKAGE_NAME` = OpenBubbles, images
  or videos, `DATE_ADDED` from 2 min before to 15 min after each waiting message. It takes the first unused
  file of the right kind (used ids in `IMessagePrefs.usedMedia`) and copies it to the iMessage media folder
  (HEIC kept; videos get a still from `loadThumbnail`). It then records the path and the real mime, size and
  dimensions (`ArchiveRepository.mediaAwaitingFiles` / `setMediaDetails`).
- When it looks: 1 s, 5 s, 15 s, 45 s, 2 min and 5 min after a placeholder arrives; when the gallery changes
  (ContentObserver); and when a thread comes to the front. It needs Android 10+ (owner column) and
  READ_MEDIA_IMAGES / READ_MEDIA_VIDEO (READ_EXTERNAL_STORAGE ≤ 12), asked when a waiting slot is tapped.
  The slot reads "Picture from OpenBubbles · tap", and a tap explains Auto-save, offering Allow or Open in
  OpenBubbles.
- Logged: each match (mime, KB, seconds after the message), missing access, and a slot still empty after 6 min
  ("is Auto-save on?").
- Extensions / a wrapper for inline replies, checked: OpenBubbles' `IMadridExtension` is for iMessage apps
  (GamePigeon-style balloons). A dev extension can be registered (developer mode), but it can only add its
  own app balloons and update them. It never sees normal messages and cannot reply inline, unsend or send
  text. An accessibility wrapper driving OpenBubbles' screen would be fragile and visible. Inline replies
  stay with the link plan.
- Activity log work paused at the user's request.

## 0.5.43 (versionCode 51) - LightDecoder's features with iMessages
- **Reply to a message:** now offered on iMessages too (`canReplyTo` no longer excludes them). It goes as an
  iMessage of its own: OpenBubbles' Reply button cannot make an inline thread reply. The reply bar says
  "(sent as an iMessage of its own)".
- **Stickers** in a Messages conversation with an iMessage chat go through OpenBubbles as iMessage. Before,
  they went through Google Messages, green.
- **Edit** on one's own iMessage (15 minutes): "Edit (in OpenBubbles)" opens OpenBubbles on the chat.
  **Reactions** on iMessages: the quick-reaction row shows, and a tap opens OpenBubbles to add the tapback
  (`openInOpenBubblesFor`, logged).
- **Reply from LightDecoder's own notification** in a Messages conversation with an iMessage chat goes as
  iMessage (`ReplyReceiver`). Without a Reply button it waits, failed, in the conversation (a tap hands it to
  OpenBubbles). Never as a text.
- Already working with iMessages: sending and receiving text, pictures, several pictures and voice messages
  (one tap in OpenBubbles), stickers, read aloud, copy, delete here, search, mute, archive, mark read
  (OpenBubbles told), Unsend, Check iMessage, notifications.
- Still only with the OpenBubbles link (plan on hold): inline thread replies, silent edits, unsends and
  tapbacks, delivered/read ticks, pictures received inline (next: Auto-save + MediaStore, see 0.5.42).

## 0.5.42 (versionCode 50) - iMessage history back in every conversation
- User report after updating: "removed history of already linked and working" chats. Nothing was deleted (no
  schema change since v2), but 0.5.38's one-to-one pairing hid iMessages in two ways. Both fixed:
  1. **Two conversations with one number:** an iMessage chat showed in only one Messages conversation per
     number. Before 0.5.38, every conversation with the person's number showed it. `iMessageFor` now falls
     back to the number lookup, except for a chat unlinked by hand.
  2. **A person with several iMessage chats** (OpenBubbles set up again gives new chat ids; or a phone and an
     email chat): only one was paired, and the older history sat in a row of its own. New pairing step 4,
     `How.SAME_PERSON`: the person's other chats with the same number or email show in the same conversation.
     The thread merges their rows (replies still go through the first chat), and the list folds them all into
     one row with the newest preview.
- Logged: "Links: ... person(s) with more than one iMessage chat; ... number(s) with more than one Messages
  conversation", and when a chat is also shown in a second conversation.
- Pictures over iMessage (user's next request, not built yet): OpenBubbles' notification carries only text
  ("Image" / "Attachment: 1 image"), no picture. Plan: with OpenBubbles' Settings → Attachments →
  "Auto-save Attachments" on, it saves received media at full quality to Pictures through MediaStore. Find
  it there by `OWNER_PACKAGE_NAME` = OpenBubbles and the time (READ_MEDIA_IMAGES/VIDEO), copy it into the
  iMessage media folder, and attach it to the placeholder message.

## 0.5.41 (versionCode 49) - Check iMessage sees the reply
- The user saw a check not update when the person replied in iMessage. Three causes, fixed:
  1. **Finding the chat:** a check started before the person had an iMessage chat in LightDecoder
     looked for the new chat by number only (`conversationWith`). A notification with only a name
     was never found. Now `IMessageChecks.watch` takes `findChat`, the same pairing as the screens
     (`BlueBubblesLinks.iMessageFor`: by hand, number, name), with the number lookup as a fallback,
     and logs when it finds the chat.
  2. **Steps that never tick:** a check sent from OpenBubbles' own screen (no Reply button, or a
     new chat) can never tick "handed to OpenBubbles" or "shown back", since nothing of it is
     visible here. Those steps are now replaced by "Sent from OpenBubbles (you tap send there)".
  3. **The reply was never notified:** OpenBubbles posts no notification for a reply in a chat that
     is open on its screen. The dialog now says to come straight back after tapping send, and the
     60 s log line says so too.
- The iMessage light's dialog has an "iMessage log" button: the log, newest first, selectable, with
  Clear. The screenshots the user sent were the Google Messages and sticker logs, which hold no
  iMessage lines.

## 0.5.40 (versionCode 48) - catching every message the notifications allow
- From OpenBubbles' source (`lib/helpers/types/helpers/message_helper.dart`, `handleNotification`):
  it posts no notification
  - for a chat that is open on its screen;
  - on its chat list, unless its setting "Send Notifications on Chat List" is on;
  - for muted chats;
  - for its own sent messages.

  With "Hide Message Text" on, each line just reads "iMessage".
- Now: such hidden-text notifications are not stored (`IMessageCapture.HIDDEN_REASON`), and
  `IMessagePrefs.hiddenTextAt` makes the iMessage light red, naming the setting; it clears with the
  next readable notification. The Blue Bubbles switch-on message and the light's explanation say to
  turn ON "Send Notifications on Chat List" and OFF "Hide Message Text" (OpenBubbles: Settings →
  Notifications), and that a chat open in OpenBubbles is not seen.
- Full sync, which the user wants, is only possible with the link: see "Goal: full sync" in
  `docs/openbubbles-link-plan.md` (on hold).

## 0.5.39 (versionCode 47) - the iMessage light
- `ui/chat/IMessageLight`: a dot in the top bar (menu item with `action_imessage_light` layout), Messages tab
  only, hidden while Blue Bubbles is off. List: blue = working, red = OpenBubbles missing / no notification
  access / notification reader stopped by Android (`MessengerNotificationListener.isConnected`). Conversation:
  blue = sends as iMessage straight through OpenBubbles' Reply button, amber = iMessage through OpenBubbles'
  screen (no Reply button held yet), grey = texts (no iMessage chat, or a group), red = as above. Tap: what
  it means, in words.
- **Unsend from LightDecoder without opening OpenBubbles is not possible with the Play Store OpenBubbles.**
  Checked its source (OpenBubbles/openbubbles-app 1.15.0): nothing exported takes commands. The only outside
  interface, `IMadridExtension` (AIDL, `com.openbubbles.messaging.MadridExtensionService`), is for iMessage
  app extensions (GamePigeon): OpenBubbles binds to them, and they can only update their own messages.
  Unsend/edit/send live in Dart (`rustpush_service.dart`) behind its own UI. A real link needs a modified
  OpenBubbles (an exported service guarded by LightDecoder's signature, calling into Dart over a
  MethodChannel), built with Flutter + Rust/NDK, replacing the user's install (uninstall, re-register with the
  relay). Offered to the user, who put it on hold: the full plan is `docs/openbubbles-link-plan.md`
  (gates first: whether a source build with placeholder FairPlay certificates can register at all).

## 0.5.38 (versionCode 46) - iMessages in the right conversation; Unsend
- **Linking** (`imessage/IMessageLinks.pair`, pure; `BlueBubblesLinks.pairs` builds it from both archives,
  cached and dropped on any conversation change of either archive). Order: by hand (thread menu "Link an
  iMessage chat..." / "Unlink iMessage chat"; an unlink is kept as "" and blocks automatic linking), same
  number/email key, then same name when unambiguous (one conversation and one chat with that name, and the
  chat has no phone number of its own that no conversation has). The conversation list (`foldIn`), the thread's
  companion, the redirect of a standalone iMessage chat and notification taps all use it. Capture now takes a
  chat title that is itself a number or email (unknown sender) as the address. Logged: link counts (by name,
  left on their own) and every link or unlink by hand.
- **Unsend** (long press on one's own iMessage): OpenBubbles' notification has no unsend button, so OpenBubbles
  opens on the chat (its own notification intent, else the share screen, else its main screen) with "long-press
  it and tap Undo Send". After 2 minutes (Apple's limit) it says so and offers Delete here.

## 0.5.37 (versionCode 45) - Check iMessage wording
- The check message is now exactly `Reply "OK" (without quotes) to this to start chatting in iMessage`
  (`IMessageCheck.TEXT`, user's wording). No code in it any more: a check is told apart from an earlier one
  by its send time. Sent twice in a row with nothing from them in between, OpenBubbles would drop the second
  as a repeat reply, so that one goes through OpenBubbles' screen (user taps send).

## 0.5.36 (versionCode 44) - Check iMessage keeps running when closed
- The running check lives in `imessage/IMessageChecks` (app-wide, one at a time), not in its dialog. "Close
  (keeps checking)" hides it; "Stop check" ends it; the thread menu reads "Check iMessage (checking...)" and
  reopens it. It polls every 1 s for 10 min, then every 5 s, and gives up after 2 h (logged). A verdict
  while the dialog is closed comes as a notification (alerts channel) that opens the conversation; the log
  marks it "(seen in the background)". Lost if Android kills the app's process.

## 0.5.35 (versionCode 43) - OpenBubbles fixes from the first real-phone try
- **"OpenBubbles is not installed" when it is** (Send iMessage): the new-chat screen was opened only with an
  `imessage://` link, and a failed start was reported as not installed. `OpenBubbles.openNewChat` now tries
  imessage:, smsto:, sms: links, then its share screen (text), then its main screen (number copied to the
  clipboard, with a notice); NOT_INSTALLED only when no package is found. Each try is logged. The user's
  OpenBubbles is `com.openbubbles.messaging` with activities under `com.localob.messaging.app` (logcat).
- **Blue Bubbles checkbox looked unticked when on**: white tick on the white box; `buttonIconTint` is now the
  surface colour (`MenuCheckBoxTest`).
- **An iMessage in OpenBubbles not in LightDecoder**: capture is more tolerant (any tag; chat id from the
  conversation shortcut when there is no `chatGuid` extra), and every OpenBubbles notification not used is
  logged once per 10 min with the reason and its shape (tag kind, channel, or "(per-chat)", category, style,
  message count, buttons, extras key names; no content). Listener connect/disconnect is logged with how many
  OpenBubbles notifications are up. LightDecoder only sees iMessages OpenBubbles notifies about (none while
  OpenBubbles is open on screen, none from before Blue Bubbles was on).
- **Check iMessage without an iMessage chat yet**: offered in a one-to-one Messages conversation with a number
  when Blue Bubbles is on; it opens a new OpenBubbles chat with the check filled in and finds the chat by
  number once OpenBubbles notifies about it.

## 0.5.34 (versionCode 42) - iMessage log
- `imessage/IMessageLog`: Blue Bubbles step by step, in app storage (200 lines, problem report section
  "== iMessage (Blue Bubbles) ==" with setup summary, chats stored, Reply buttons held) and in logcat,
  tag `LDiMessage` (`adb logcat -s LDiMessage` on a real phone; the device test's "Show the result" step
  prints it). Logged: Blue Bubbles on/off and state changes (OpenBubbles package + version, notification
  access); each OpenBubbles notification with new lines (from them / from me in OpenBubbles, Reply button
  yes/NO, new chat), unreadable message notifications, a Reply button going away; each send's route from a
  Messages conversation (silently through the Reply button, OpenBubbles' screen and why, or TEXT/green and
  why); the Reply button result; how long OpenBubbles took to show a sent message back; hand-offs (text,
  file types); Mark As Read missing; every Check iMessage step with seconds, the verdict BLUE/GREEN, a
  stall after 60 s, closing early. Content-free: chats are `chat#xxxx` (SHA-256 of the chat id, 4 hex);
  no text, names, numbers, emails or chat ids (tested in BlueBubblesScreenTest and on the emulator).

## 0.5.33 (versionCode 41) - several pictures at once, voice messages, Check iMessage
- **Several pictures in one go** (thread composer): the picker takes up to 10 pictures/videos
  (`PickMultipleVisualMedia`); the attachment bar reads "3 attachments". Each picture goes out as a
  message of its own, in the order picked, the text after the last, the reply on the first. Not one
  multi-part request on purpose: in 0.5.1 the phone kept only one part of a picture+caption send, so a
  message with several media parts would most likely arrive as one picture. That is also how Google
  Messages itself sends several photos over RCS. In the thread, picture-only messages from the same
  person within 3 minutes are drawn as one stack with one time line (`ThreadItem.Message.stackedWithNext`,
  `ThreadItems.stacks`). Received messages that do carry several pictures already showed them all.
  WhatsApp sends each picked file as its own message too; iMessage hand-off passes them all to OpenBubbles.
- **Voice messages** (Google Messages conversations, and iMessage chats inside them via OpenBubbles):
  the waveform button next to dictation records (RECORD_AUDIO, asked on first tap; `uses-feature`
  microphone not required). `VoiceRecorder` = MediaRecorder AAC mono 44.1 kHz 32 kbps in .m4a, sent as
  `audio/mp4` (Outbox maps .m4a to audio/mp4: some Android versions say audio/mpeg). Recording bar:
  delete, red dot, timer, send. Under 1 s is not sent; max 10 min in RCS chats, 3 min otherwise (MMS);
  leaving the screen throws a recording away. Files in `cache/voice`, purged after a day.
- **Playing audio in the bubble**: any `audio/*` part (received or sent) shows play/pause, a bar that
  can be moved while it plays, and the time (`VoicePlayer`, one at a time, pauses on onStop). Missing
  files are downloaded through the link first (`audioFileFor`).
- **Check iMessage** (thread menu of a Messages conversation with the person's iMessages in it):
  no test machine can sign into iMessage, so it uses the person's iPhone. It sends "LightDecoder
  iMessage check NNNN. Please reply OK." as an iMessage (shown before sending) and ticks off live:
  handed to OpenBubbles, shown back by OpenBubbles (sent to Apple), their reply. An iPhone replies
  the way the thread shows on it, so a reply through OpenBubbles = blue, a reply through Google
  Messages = green (with what to do). Logic in `imessage/IMessageCheck` (pure, over both archives).
  Also runs on the emulator (`BlueBubblesDeviceTest.checkIMessageReadsTheColourFromHowTheIPhoneReplies`,
  stand-in plays the iPhone). OpenBubbles needs no Apple ID for this: the phone number registration
  through the relay is what makes it blue; keep "Start new conversations from" on the number.
- Tests: `ui/VoiceAndPicturesTest` (7), `imessage/IMessageCheckTest` (7), 2 more in `BlueBubblesScreenTest`. On-device Blue Bubbles test (`device-test.yml`) passed on an
  Android 14 emulator (run 44414229977).
- Not verified on a real phone yet: how Google's phone app labels an m4a sent from the web link
  (expected: its own audio player), and the stack look with real pictures.

## 0.5.32 (versionCode 40) - texts to iPhones never go green
- Owner's ask: texts to iPhone users must show blue on their iPhone. In a Messages conversation that has a
  companion iMessage chat (Blue Bubbles), send() never sends SMS/RCS any more: silently through
  OpenBubbles' Reply button when `sendsAsIMessage(text)`, else (no Reply button since the app started, a
  repeat text, or a picture) `handOffToOpenBubbles` opens OpenBubbles on that chat with the text/picture
  filled in for one tap. The hint always says "iMessage" there. Fixed on the way: the hand-off's
  "still on screen" check now accepts the companion chat. Test: BlueBubblesScreenTest
  `toSomeoneWithAnIMessageChatATextNeverGoesGreen`. 666 tests pass. Next version: 0.5.33 / 41.
- A person with no iMessage chat stored yet still gets SMS/RCS: LightDecoder cannot know they have an
  iPhone until an iMessage from them arrives through OpenBubbles ("Send iMessage" in the menu starts one).
  Sending silently to anyone would need an API in OpenBubbles (or a fork); proposed, not built.

## Blue Bubbles setup that works (2026-11-18)
- The owner's OpenBubbles failed with "Token not found": adb logcat showed rustpush's activation at
  albert.apple.com answered without a DeviceCertificate (`failed to connect Failed to parse Albert Cert!`).
  Since Oct 2026 Apple refuses activations that look like an iPhone. Fixed by replacing JJTech's
  ValidationRelay with **Validation Relay+** (github.com/mkitchingh/ValidationRelay-plus, TrollStore .tipa
  from its releases, built by its own CI; source checked: talks only to Apple and the chosen relay) with
  **Report as Mac** on, then a fresh OpenBubbles setup. OpenBubbles then registered.
- `tools/validation-relay/` (our patch of the old relay, with a JSON event log) and `codemagic.yaml` are
  superseded by that; kept only for reference. GitHub's macOS runners did not start because the account's
  Actions budget was at $0 (owner raised it).
- iPhone 7 relay: iOS 15.x, TrollStore, signed out of Apple ID, iMessage/FaceTime off, plugged in,
  Validation Relay+ open with Keep Awake. Keep its "Copy Identity" backup: Apple activates a serial once.

## 0.5.31 (versionCode 39) - Blue Bubbles: one conversation per person, iPhone-style
- Owner's ask: iMessages in the SAME chats as texts, shown blue, not separate chats.
- `ui/chat/BlueBubblesLinks` matches an iMessage chat to a Messages 1:1 conversation by the other
  person's address (`IMessageAddress.key`: email lower-case, phone = last 10 digits). The archives stay
  separate; only the screens merge.
- ThreadActivity (Messages conversation): `companionId` = the matching iMessage chat; loadNow also reads
  its rows (from as far back as the texts shown, when the window is full) and interleaves them by time;
  `iMessageIds` + `MessagesAdapter.blueFor` colour the user's iMessages blue; per-message actions go to
  `backendFor(row)`; a text goes as an iMessage when `sendsAsIMessage(text)` (the companion has a Reply
  button and it is not a repeat), else as a normal text; the hint says "iMessage" then. The companion is
  marked read with the conversation and counts as on screen for notifications. An iMessage thread opened
  by itself (a notification) moves to the matching Messages conversation (SINGLE_TOP intent).
- ConversationsActivity.foldIn: a matched iMessage chat is not its own row; its newest message, time and
  unread fold into the Messages row. Unmatched iMessage chats (and groups) stay rows marked iMessage.
- Pictures still hand off to OpenBubbles only from an iMessage-only chat; in a merged conversation a
  picture goes as MMS/RCS. Next version: 0.5.32 / 40.

## 0.5.30 (versionCode 38) - Blue Bubbles (iMessage inside the Messages tab)
Owner's ask (2026-11-18): a white checkbox "Blue Bubbles" in the Messages tab's overflow menu (between
"Refresh from phone" and "Link settings") so the Messages tab itself sends and receives iMessages; NOT a
separate tab. The owner sets up an iPhone 7 (iOS 15.x, TrollStore + JJTech's ValidationRelay) and the
OpenBubbles Android app (package com.openbubbles.messaging) themselves.
- **Design chosen: OpenBubbles is the iMessage client; LightDecoder mirrors it.** The listener
  (`messenger/MessengerNotificationListener`, one listener for both) reads OpenBubbles' MessagingStyle
  notifications (extras `chatGuid` = the chat's UUID, `messageGuid` = newest message; the sender's
  Person uri is tel:/mailto: in 1:1; groups by MessagingStyle.isGroupConversation) into a hidden
  `ChatService.IMESSAGE` with its own
  archive. Replies go through the notification's Reply action (RemoteInput key `text_reply`, OpenBubbles
  sends in the background); Mark As Read through its SEMANTIC_ACTION_MARK_AS_READ action. New chats and
  attachments hand off to OpenBubbles (`imessage://<addr>?body=`, or ACTION_SEND with
  EXTRA_SHORTCUT_ID=chatGuid); the user taps send there. Research (7 readers over the OpenBubbles,
  rustpush and ValidationRelay sources) is summarised in this entry; file:line evidence was in the session.
- **What was built** (commits 511027b..d600249): `imessage/` (IMessagePrefs file "imessage" with the
  checkbox, notify switch and a salt for opaque notification tags; OpenBubbles = package names, intents,
  chat-id parsing; IMessageCapture; IMessageReplies = in-memory Reply/Mark As Read/open buttons per
  chatGuid; IMessageManager = the ChatBackend, archive `imessage-archive.db`, capabilities none).
  Message ids are `ob:`+hash(chat, time, sender, me/them, text); a reply sent from here is stored as
  `ld:<tmpId>` when handed over, and OpenBubbles' echo of it (own line, same text, within 3 min) is
  dropped. Mark As Read is pressed only after something new arrived. `ui/chat/BlueBubblesSetup` runs the
  checkbox (needs OpenBubbles installed, then notification access; comes on when the user returns with
  access). ConversationsActivity merges iMessage rows into Messages' Inbox/Archived (pinned, then
  newest), ConversationItem carries its service (adapter ids keyed by service+id), badges add iMessage
  unread to Messages, `tabServiceOf` maps IMESSAGE to the Messages tab. ThreadActivity: outgoing bubbles
  in iMessage blue (#0A84FF, `MessagesAdapter.blueOutgoing`), send() hands off to OpenBubbles for
  pictures/stickers or chats without a Reply button (copy in cache/shared via FileProvider, ACTION_SEND
  with EXTRA_SHORTCUT_ID=chatGuid), failed iMessages hand off on tap, no reactions/quotes/read-notify for
  iMessage, menu "Open in OpenBubbles", and "Send iMessage" in a Messages 1:1 chat (opens the stored
  iMessage chat with the same number, matched on the last 10 digits, else OpenBubbles' new-chat screen).
  The overflow menu's checkbox uses `ThemeOverlay.LightDecoder.MenuPopup` (colorOnSurface = white on dark).
- **Review fixes** (an 8-agent review against OpenBubbles' source): chat ids are UUIDs, so nothing is
  parsed out of them (address only from the sender's handle, kept from before when a post has none);
  OpenBubbles drops a reply equal to the last one for the same messageGuid, so that is refused here
  (`IMessageReplies.REPEAT`, hand-off instead); Mark As Read is still pressed after a restart (a showing
  notification with their lines = unread in OpenBubbles); only messages sent from here (`ld:`) match
  OpenBubbles' line for them, each once, and are replaced by it; deleted messages (ids) and chats
  (time) are remembered in IMessagePrefs so the notification does not bring them back; sendText throws
  NO_REPLY_BUTTON (after storing the failed row) so a notification reply is not shown as sent; no share
  shortcuts for iMessage (they would expose the chat and cannot be opened); stickers hand off all of them
  without clearing the draft; long-press Retry hands off like a tap; Messages search includes iMessage;
  checkSetUp/empty card count iMessage, Delete archive only the Messages archive; hand-off copies live in
  cache/shared/imessage/ and go after a day; the checkbox colour is set through checkboxStyle.
- Tests: imessage/IMessageCaptureTest, IMessageManagerTest, ui/BlueBubblesScreenTest. Not tried on a
  phone with OpenBubbles: the notification format is from OpenBubbles' source (commit eed1b63, Apr 2026).
- **Limits of that design** (tell the owner): no history; nothing for chats open in OpenBubbles, muted
  there, or sent from other devices; attachments arrive as text ("Attachment: …"); tapbacks arrive as
  text; a reply needs a live notification for that chat (else hand-off); OpenBubbles' notifications must
  stay on (set them Silent to avoid double alerts).
- **Why not embed OpenBubbles' library (rustpush) so LightDecoder is the iMessage client:** (1) its
  public FairPlay activation certificate expired 2024-10-11 and a source build was reported refused by
  albert.apple.com (rustpush issue #18, Jan 2026); OpenBubbles' working keys are private; (2) Beeper's
  hosted relay (registration-relay.beeper.com) needs an X-Beeper-Access-Token (OpenBubbles ships a shared
  "burner" token; not ours to reuse), so the owner would need a self-hosted relay; (3) rustpush is SSPL-1.0
  (exception for OpenBubbles only): an APK combining it with LightDecoder's AGPL code could never be given
  to anyone; (4) every Apple and Beeper host is blocked from the cloud build container, so nothing could be
  tested. Do not run OpenBubbles and an embedded client on the same number (they would knock each other off).
- Next version: 0.5.31 / 39.

## 0.5.29 (versionCode 37) - share to LightDecoder, edit a WhatsApp message
- **Share target.** `ui/share/ShareActivity` (exported) takes ACTION_SEND (text, image, video,
  audio) and SEND_MULTIPLE (image, video): pick a linked service and a conversation. One file
  (and any text) opens the thread with it in the composer (`RelayIntents.threadWithShared`,
  `ThreadActivity.takeShared`); several files are sent after one question. Shared files are copied
  to `cache/shared-in/` first (`SharedContent.copyIn`, kept a day), because the sharing app's
  grant ends with the share screen. Only other apps' `content:` uris are taken: a `file:` path or
  a uri of the app's own provider could name private files. `ViewerActivity`'s older "Open with
  LightDecoder" entry for pictures is still there, so pictures show two entries.
- **Direct share.** `chat/ShareShortcuts` pushes a long-lived shortcut for a conversation when the
  user sends to it from the thread or the share screen (`res/xml/shortcuts.xml`, meta-data on
  InboxActivity); Android puts them in the share sheet's top row and under the launcher icon.
  Removed on deleteConversation and wipeArchive. Messenger and Discord cannot be targets (no
  backend to send through).
- **Edit (WhatsApp only).** `WABridge.EditText` (whatsmeow `BuildEdit`) -> `WaBridge.editText` ->
  `WaManager.editMessage`; `Capability.EDIT`; "Edit" in the message sheet when `EditRule.canEdit`
  (own, text only, under 15 minutes; the bridge allows whatsmeow's 20). The archive has no
  "edited" mark yet. **Unsend already existed** for WhatsApp: Delete -> "Delete for everyone".
- **Google Messages cannot edit or unsend**: libgm v0.2610.0 has no such action in its protocol
  (ActionType has DELETE_MESSAGE only, which deletes on the user's own phone). Not something to
  add without the protocol.
- **Swipe between apps.** A sideways swipe along the top bar (the switcher or the empty bar beside
  it) selects the next app's tab, leftwards for the next, going round at the ends
  (`ServiceTabStrip.swipeListener`); it works on every screen that has the switcher.
- None of this was tried on a phone. Next version: 0.5.30 / 38.

## 0.5.28 (versionCode 36) - Smart cut: the full U-2-Net
- The owner chose "Model B": the full U-2-Net (Apache-2.0, 168 MB, sha256 8d10d2f3...2b491, from
  rembg's release assets) now finds objects instead of U-2-Net-p. It is over GitHub's 100 MB file
  limit, so it ships as `assets/models/u2net.onnx.0` + `.1`; `SubjectCutter.fullObjectsModel` joins
  them once into `noBackupFilesDir/models/u2net.onnx` and the runtime loads it from that file
  (mapped, not held in the Java heap). U-2-Net-p stays as the fallback. APK about 320 MB.
- **AUTO still picks the people model when people cover 2% of the picture**, so photos of people
  (and statues of them) are cut by RVM as before; the new model changes Objects / Both and what
  people hold. Changing that rule is the next thing to try if cuts of people still look ragged.
- BiRefNet-lite ("Model A") was cleaner but needs about 7 GB of memory at 1024 px: not for a phone.
- Not trained here: no GPU or dataset in this environment. Next version: 0.5.29 / 37.

## 0.5.27 (versionCode 35) - when a message was read
- Holding one of the user's own messages that shows the read tick now says when it was read, at
  the top of the actions sheet (`sheet_message_actions.readInfo`, `ui/chat/ReadInfo`).
- Google Messages gives no time with "read", so `reactions/ReadTimes` (read_times.db, cleared with
  the archive, not created until needed) notes when the link sees a message turn to read:
  `RelayManager.onMessage` (where `wasUnread` is worked out) and `WaManager.onReceipt`. Same
  three wordings as reaction times: seen live, "at or before" when caught up, not known when it
  was already read on first load. Test: `ReadTimesTest`.

## 0.5.26 (versionCode 34) - Turn button; a calmer archive wipe
- **Sticker maker "Turn"** (beside "Back to original picture"): the picture a quarter turn
  clockwise per tap, for one that still comes in sideways (a file without its camera's rotation
  note, or a sticker whose original was kept sideways before 0.5.25). It starts over like a new
  picture (no cut, brushing or taps); a sticker being edited keeps the turn when saved
  (`StickerMakerActivity.turnPicture/usePicture`, test in `StickerEditTest`).
- **`ReactionTimes` no longer creates its database just to clear or read it.** `clear` runs inside
  `RelayManager.wipeArchive`, which a test gives only 200 ms when another phone's archive goes;
  CI failed once there (`RelayManagerTest.anotherPhonesArchive...NotDeletedLate`, "timed out
  waiting for the connect", run 44143117327). Not reproduced locally (22 passes, also under load
  and with a 50 ms budget), so this removes the work my reaction feature added to that step
  rather than proving the cause. `RelayTestEnv.eventually` now prints the end of the link's log
  when it times out, so a repeat says what the link did instead.
- `OutboxTest.aSentMessageWhoseEchoWasLostIsSettledByLookingItUp` waited for the outbox entry to
  go and then asserted at once that the unconfirmed list was empty, which is written a moment
  later; it failed once on an overloaded machine. It now waits for that too.
- **Smart cut, not changed yet:** tried on the owner's statue photo, BiRefNet-lite (MIT, 224 MB,
  1024 px, 7 s on the build machine) cuts far cleaner than U-2-Net-p; full U-2-Net (Apache-2.0,
  176 MB, 0.3 s) is in between. Waiting for the owner's choice (APK size, speed on the phone).

## 0.5.25 (versionCode 33) - hotfix: camera photos sideways
- BitmapFactory ignores a JPEG's EXIF orientation, so portrait camera photos came out sideways
  in the sticker maker (and library import), the viewer, the conversations, and when a photo was
  shrunk before sending (re-encoded without the note, so it was *sent* sideways too).
- `heif/ExifOrientation` (androidx.exifinterface) turns non-HEIF decodes upright in
  `Media.decode`, `Media.decodeFirstFrame` and `MediaLoader.decodePreview` (AttachmentPrep goes
  through the latter). HEIF is left alone: libheif / ImageDecoder apply its rotation already.
- Stickers made before this keep a sideways original (saved without the note): pick the
  picture again (or use Turn, 0.5.26). Test: `ExifOrientationTest`.

## 0.5.24 (versionCode 32) - hotfix: messages in a row went out slowly
- **Cause:** each Google Messages send returned only when the phone had answered (seconds), and
  the outbox sends one at a time to keep order, so a burst went out one phone round trip apart.
- **Fix:** libgm patch g (`Client.SendMessageAsync`, see third_party/.../PATCHES.md); bridge
  `StartText` / `FinishSend` (gmbridge/sendpipe.go); `RelayBridge.startText` returning a
  `PendingSend`. `Outbox.drain` starts each text once Google accepted the previous one and
  collects the phone's answers alongside, at most `MAX_TEXTS_IN_FLIGHT` (6). Attachments still
  go alone, after the texts ahead of them. Lookups of unconfirmed sends now run after the queue
  (interrupted entries still before it), so they never hold up new messages.
- Trade-off: a text the phone answers with a transient failure (FAILURE_2/3) is retried after
  the ones behind it went out, so it can land after them. Tests: `OutboxPipelineTest`,
  gmbridge `sendpipe_test.go`. WhatsApp was not changed (its sends wait only for WhatsApp's
  server).

## 0.5.23 (versionCode 31)
- Messenger tab: "Sent a photo / video" lines get an icon and open the conversation in the
  Messenger app (or Facebook's page without it); `messenger/MessengerMedia`. The notification
  never carries the file itself.
- Facebook sign-in on the Messenger page: password-manager tip, and when Facebook asks for a
  code, "Approve in the Facebook app" (`MessengerWebState.CHECK`).

## 0.5.22 (versionCode 30, on main)
- **Everything merged into main** (PR #1): this branch line up to 0.5.21, plus from session
  `ccr-4fee5e9f-jrrlhu`: the **Messenger tab** (inbox from Messenger's notifications, replies
  through their Reply button, Facebook's page in its own `:messenger` process; listed before
  WhatsApp in the switcher; `docs/messenger-hybrid.md`) and **reaction times** (hold a reaction:
  who and when; `reactions/ReactionTimes`, `ui/chat/ReactionDetails`).
- **CI fixes on main:** setup-android installs `platform-tools` only (Google dropped the `tools`
  package it asked for by default), and both jobs use **JDK 21** (Robolectric on sdk=36 refuses
  Java 17). Merge main into a branch before its next PR, or its CI fails the same two ways.

## 0.5.21
- **App switcher replaces the tab row** (`view_app_switcher.xml`, `ServiceTabStrip.attachSwitcher`):
  the toolbar title is "Messages ▾" / "Discord ▾"; a tap lists the apps with unread counts; the
  red count beside the switcher is the *other* apps' unread (fixes the badge covering "Messages").
  The `services` TabLayout is kept but GONE: it is still the model (selection, badges) the screens
  and tests use. While searching, the SearchView takes the toolbar (switcher detached).
- **Discord top bar: one 44 dp row**, no back arrow. Switching apps fades (160 ms, `res/anim`),
  and Discord -> list uses SINGLE_TOP so the list is brought forward, not rebuilt.
- **Discord speed**: `DiscordWarmup` service in ":discord" (engine only, no page or network,
  only once the tab has been used), `offscreenPreRaster`, renderer priority IMPORTANT.
- Tests: `AppSwitcherTest`, updated `ServiceTabsTest`, `DiscordManifestTest`, `DiscordFitTest`.

## 0.5.20
- **Tab order: Messages, Discord, WhatsApp** (Discord is added after the first service, in the
  conversation list and on the Discord screen).
- **Discord tab made "firmer"** (`ui/discord/DiscordPage.kt`): the page view is kept alive in
  the Discord process between visits (paused, timers stopped) instead of reloading each time;
  `FirmWebView` has no overscroll, no zoom, no sideways drag of the whole page; surface-colour
  background (no white flash); `onRenderProcessGone` recreates the page instead of crashing.
  Tests: `DiscordPageTest`. Not tried on a phone.

## 0.5.19
- The user signed in to Discord in the tab on their phone (Galaxy Z Fold 7); the web view works.
- **Discord tab fit** (`discord/DiscordFit`, `DiscordActivity.applyPageWidth`): the page is laid
  out at a CSS width and the view scaled to fill the screen. "Page size" menu, remembered
  separately for narrow (< 600 dp, folded) and wide (unfolded) screens; Automatic = natural size
  when narrow, at least 940 CSS px when wide (Discord's side-by-side layout). Larger sizes use
  textZoom. Fold/unfold handled in place (`density` added to configChanges).
- **Discord top bar is one row**: the tab strip and arrow sit inside the toolbar; no title or
  address subtitle. Tests: `DiscordFitTest`.
- Not verified on the Fold: how the scaled page looks unfolded, and whether Discord's website
  goes side-by-side at 940 px.

## 0.5.18
- **Discord: sign in with a QR code** (`discord/DiscordQr`, `DiscordActivity` "Sign in with QR
  code" in the sign-in banner and menu). Gives the page a computer-size window scaled to fit so
  Discord's sign-in QR appears, reads it off the screen (PixelCopy + zxing, only
  `https://discord.com/ra/<code>` accepted), and offers "Approve in the Discord app" (VIEW intent
  to com.discord) or the code drawn large for another device. Back to phone width once signed in.
  **Passkeys cannot work in the WebView** (see docs/discord-web-view.md); the QR route lets the
  user sign in to the Discord app with a passkey and approve the tab there.
  Unverified (discord.com is blocked from the build environment): that the QR shows at 1100 CSS
  px in a WebView, and that the Discord app acts on an opened /ra/ link. Tests: `DiscordQrTest`.

## 0.5.17
- Merged `origin/discord-tab` (0.5.16, fast-forward) after reading it; first compiled and tested
  here: full suite (510 then 511 tests) and lint pass. Its "not compiled" note below is resolved.
- **Service tab strip** (conversation list and the Discord screen): `TabLayout` in scrollable mode
  (scrolls sideways when the tabs do not fit) beside a ▾ button (`servicesMenu`, tinted
  colorOnSurface: white in dark mode) that opens a list of every tab with the current one ticked
  (`ui/chat/ServiceTabStrip`). Test: `ServiceTabsTest.theTabsScrollAndTheArrowListsThemAll`.
- Discord tab still not tried on a phone (WebView sign-in, CAPTCHA, the ":discord" process).

## 0.5.16
- **Discord tab** (`ui/discord/DiscordActivity`, `discord/`): a tab after WhatsApp in the
  conversation list (`Features.DISCORD`; not a `ChatService`, so no backend, archive, badge or
  notifications). It opens Discord's website, unmodified, in a WebView. No bridge, no token, no
  injected script, no user-agent override; "Open Discord app" hands the conversation on screen to
  the official app. Rules and the fact-check behind them: `docs/discord-web-view.md`.
- **Its own container:** `android:process=":discord"` plus `WebView.setDataDirectorySuffix`
  (`DiscordProcess.enterIfDiscordProcess`, first line of `LightDecoderApp.onCreate`, which then
  returns: none of the links' managers exist in that process). Needed because `SignInWebData`
  deletes the main process's whole WebView folder after a Google sign-in. Android 9+ only; the
  tab is hidden below that. Do not move the screen into the main process or add a WebView to it
  before the suffix is set.
- **Not compiled, not run on a phone:** this was written in a session with no Android SDK. Only
  the plain JVM tests ran (`discord/Discord*Test`, 11 tests). `ServiceTabsTest` and
  `MailScreensTest` were edited for the extra tab and have NOT been run. First thing next
  session: `./gradlew :app:testDebugUnitTest :app:assembleDebug`.

## 0.5.15
- **"Read" notifications** (`relay/ReadNotifier.kt`: `ReadNotifier`, `ReadNotifyPrefs`,
  `AppVisibility`). When one of the user's messages turns OUTGOING_DISPLAYED (Google Messages:
  `RelayManager.onMessage` compares with the stored row before the upsert; WhatsApp:
  `WaManager.onReceipt` on READ/PLAYED receipts), a notification "<name> read your message"
  with the message's start goes on its own channel "Read receipts" (IMPORTANCE_DEFAULT), one per
  conversation (tag "read:" + the messages notification's tag, so no WhatsApp ids), replaced by
  the next, cancelled when the conversation is opened. Rules: on for everyone by default; only
  while no LightDecoder screen is started unless "Also while LightDecoder is open"; off per
  conversation (Settings > "Choose who to be notified about", or the conversation's menu "Notify
  me when they read my messages"); never for a message read over 3 days after it was sent.
  Settings section `section_read_notify.xml` / `ui/relay/ReadNotifySection` sits under
  "Message notifications" in both the Google Messages and WhatsApp link settings (the prefs are
  shared; the people list shows that service's conversations). Not for Gmail.

## 0.5.14
- **iPhone tapbacks shown as reactions** (`ui/chat/Tapbacks`, applied in `ThreadActivity.submit`
  before `ThreadItems.build`; display only, nothing stored changes). Reads the English texts an
  iPhone sends to non-iPhones: Loved / Liked / Disliked / Laughed at / Emphasized / Questioned,
  "Reacted <emoji> to", and "Removed a heart from" etc., on a quoted text (cut-short quotes
  ending in "…" match by start) or on "an image / a photo / a sticker / a GIF / a video /
  an audio message / an attachment". The latest earlier message that fits gets the emoji (as a
  ReactionDto from the sender); one tapback per person per message, as on an iPhone; the text
  is hidden. Unmatched texts (target not loaded) stay as text. Not yet applied to the inbox
  preview or notifications, which still say "Loved an image".

## 0.5.13
- Fix: tapping Remove on something and then Keep on it again left it removed (removes always
  beat keeps). `TapCutter.combine(found, steps)` now applies taps in the order made: start
  empty if any tap is a Keep (else from what Smart cut found), then each Keep adds and each
  Remove takes out, so a later tap on the same thing undoes an earlier one.

## 0.5.12
- **A tap finds the thing under it** (`sticker/TapCutter`): EfficientSAM ViT-T
  (`assets/models/efficient_sam_vitt_encoder.onnx` 25 MB + `_decoder.onnx` 17 MB, Apache-2.0,
  from github.com/labelmeai/efficient-sam release onnx-models-20231225). The picture is encoded
  once when the first tap is made (about 1.2 s on the build machine), each tap decoded in about
  50 ms; the first of the three masks (the whole thing) is taken, made in-or-out, fitted to the
  picture's edges, tidied, and crumbs under 5% of its main piece dropped.
  New tap rule (`TapCutter.combine`): keep taps define what stays (the union of what is under
  them, found by the other models or not: a held bottle); with no keep tap, what Smart cut
  found; remove taps take their thing out (grown a little, slivers opened away).
  If the tap model cannot run, the older `SubjectPick` piece-choosing is used.
  Tried on the user's picture: man + bottle, man alone, woman (two taps: her and her hoodie).
- APK is now about 157 MB. GitHub repository files (raw/LFS) are blocked from this
  environment; only release assets download, which is why these model sources were chosen.

## 0.5.10
- **Choose who or what to keep** (sticker maker, under Smart cut): `PickView` shows the picture
  with what the cut drops dimmed; taps are Keep or Remove marks (`StickerProject.Edits.keepTaps /
  removeTaps`, original's pixels). `sticker/SubjectPick.apply` narrows the mask on a 256 px grid:
  keep taps keep their pieces and drop untapped ones, remove taps drop theirs, and a piece with
  both (people touching) is divided by cheapest path with a colour-change cost, so the line
  falls on the edge between them. Touching people in similar colours may need a second tap.
- **Auto keeps what people hold** (`Subjects.peopleHolding`): each connected piece of the objects
  mask that touches the people mask is added to it, unless the part beyond the people is more
  than half their area (then it is taken for furniture or the room). Only as good as the small
  objects model: what U-2-Net-p does not see (a clear glass, say) is not added.
- **Smart cut tuning** (tried on the user's picture and samples): two working sizes, a mirrored
  second pass and a contrast boost made the masks no better or worse, so the models run once
  as before. What helped: `SubjectMask.cleaned()` (small holes filled, specks dropped with their
  faint rim, edge one pixel in against background fringe), the held-object rule only trusting
  objects confidence above 190, and a **Sharpen** slider (`Options.sharpen`, unsharp mask that
  ignores transparent neighbours) for soft sources such as video frames.
- **Send several stickers**: "Send several" in the sticker panel marks tapped stickers (up to
  10) and sends them one after the other in the order tapped (`ThreadActivity.sendStickers`),
  stopping at the first failure.

## 0.5.9
- **Smart cut keeps whole people.** U-2-Net-p alone lost bodies (dark clothes, dim rooms), and so
  did bigger general models (silueta, isnet-general-use; tried on the user's picture). Added a
  people model: Robust Video Matting, MobileNetV3 (`assets/models/rvm_mobilenetv3.onnx`, 15 MB,
  GPL-3.0, sha256 88d45312...), run on one frame with empty memory at about 256 px
  (`downsample_ratio`), which is where it judges whole bodies best. `SubjectCutter` now returns
  `Subjects(people, objects)`; `Options.smartKind` (AUTO = people if they cover 2% of the
  picture, else objects; PEOPLE; OBJECTS; BOTH) picks the mask, and `Options.smartKeep` (0..100)
  moves the line between kept and cut (`SubjectMask` holds raw confidence now).
- **Smart cut is a toggle button beside "Choose picture"** (`smartCut`); its choices (kind, keep
  less/more) appear under the tool buttons. The "Cut away a plain background" switch is the
  flood fill only, and the two are mutually exclusive. Saved projects still use
  removeBackground + smart.
- Tests run both real models (`pictures/astronaut.jpg`, NASA public domain; `coffee.jpg`).

## 0.5.8
- **Smart cut-out** (sticker maker, "Remove background" > "Smart cut-out", on by default for new
  stickers): `sticker/SubjectCutter` runs U-2-Net-p (`assets/models/u2netp.onnx`, Apache-2.0,
  sha256 309c8469...) with ONNX Runtime 1.22.0 (MIT) on the phone, then fits the 320 px answer to
  the picture's edges with a guided filter (`SubjectMask`). `StickerMaker.cutOut/make(subject =)`;
  without a mask (`Options.smart` off, model failed, no subject found) the old flood fill is used.
  The mask is not saved with a project; it is found again when the sticker is edited.
  **Do not use ML Kit / Google Play services for this**: they are proprietary and cannot ship in
  this AGPL app (the `bundleLicenses` gate rejects them). The runtime is left out for x86_64
  (APK size); unit tests use the desktop `onnxruntime` jar and run the real model on
  `test/resources/pictures/coffee.jpg` (CC0, scikit-image). APK is now about 100 MB.
- Traced cuts follow a smooth curve through the finger's points (`StickerProject.outlineOf`).
  Stickers traced before this come out very slightly different when edited and saved again.
- **Title under a sticker**: `Options.caption` (max 40 characters), white with a thin dark edge,
  in a 64 px band taken from the picture's height.
- **Save as new** while editing: adds a sticker beside the one being edited ("Save changes"
  replaces it, as before).
- Not verified on a real phone (model speed and memory there especially).

## 0.5.7
- **Stickers others send** (iPhone or Android): "Add to my stickers" in a message's touch-and-hold
  menu (any picture or sticker), in the picture gallery's menu and in the picture viewer's top bar
  (also the sticker inbox). `StickerLibrary.addPicture(bytes)` decodes the first frame (HEIC,
  WebP, GIF, PNG...), keeps it as a library sticker and saves an editing project with no outline,
  so it can be edited like one the user made. Downloads the full picture first when needed.
  Tests: `sticker/ReceivedStickerTest`.

## 0.5.6
- Fine-tune: "Redo stroke"; "Clear brushing" is undoable (Redo brings the strokes back in order);
  "Redo cut-out" after "Undo cut-out".
- Thread top bar: no phone number under the name (only typing/online/last seen, or a group's size).
- Known flaky under full-suite load: `LinkRound2Test.aLoadThatOutlivesAThreadSwitch...` (it steps
  the main looper one task at a time); passes alone. Worth making deterministic.

## 0.5.5
- Tracing takes on the first touch: the sticker maker's page (`DrawingScrollView`) is locked while
  tracing or brushing (a settling fling used to swallow the first touch), the picture is scrolled
  into view, fast strokes use every batched point, and a trace is judged by its size (24 dp), with
  a hint when it is too small instead of silently dropping it.
- The thread's toolbar avatar is drawn only when it changes, before the title (redrawing it on
  every refresh disturbed the thread-switch ordering LinkRound2Test checks).

## 0.5.4
- The sticker panel has an "Edit stickers" button (pencil): while on, a tapped sticker opens in
  the editor instead of being sent; a hint line says touch and hold edits or deletes.

## 0.5.3
- Editing made stickers: touch and hold a sticker in the sticker panel > Edit (or Delete). The maker
  opens with how it was made (`sticker/StickerProject`: the original picture plus options, traced
  outline and brush strokes as points, kept in filesDir/my-stickers/projects/<name>/); Save
  replaces the sticker in place (and its gallery copy); "Back to original picture" undoes every
  edit. Stickers made before 0.5.3 have no project and are edited as they are.

## 0.5.2
- Thread top bar: the conversation's avatar next to the name, and a call button for one-to-one
  conversations with a phone number (opens the dialer with the number; no call permission).
- Sticker maker: outline thickness slider (2-40 px of the 512 px sticker, default 12).
- Made stickers are also copied to the gallery (Pictures/LightDecoder Stickers, Android 10+);
  "Add from gallery (restore stickers)" in the sticker panel brings them (or any picture) back after
  a reinstall. App-private storage already survives updates signed with the release key.

## 0.5.1 (hotfix)
- **Gmail paused** (user's request): `chat/Features.GMAIL = false` hides the tab and stops the
  background check; the code and tests stay.
- **Pictures:** a picture and its text are now sent as two messages (picture first). The phone's
  echo of a picture+caption send had come back with the text only.
- **Problem report** (home menu and Google Messages link settings > "Report a problem"): app and
  phone versions, link states and settings, the send queue, the latest outgoing messages' states,
  and the activity logs, shared as text. Content-free (tested). New log lines: attachment queued
  (type, size before/after, RCS or SMS/MMS), Google accepted it, the phone's echo (with
  "THE PICTURE IS MISSING" when it is), and outgoing picture status changes.
- **Pairing:** the bridge is loaded when setup opens; the start of pairing is retried once by
  itself on pairing_init_timeout / pairing_in_progress / connection_closed / internal; Go's start
  watchdog is 35 s (was 60).
- **Duplicate devices:** pairing again now revokes the pairing it replaces with Google (Go
  `revokeReplaced`), so the phone lists LightDecoder once. Entries left by earlier installs (keys
  gone with the uninstall) can only be removed on the phone.

## 0.5.0: the Gmail tab
- A third service, `ChatService.GMAIL`: IMAP (imap.gmail.com:993) to read and SMTP
  (smtp.gmail.com:465) to send, with the user's Gmail address and an **app password** (the user's
  choice; needs 2-Step Verification). Library: Jakarta Mail for Android 1.6.7 (EPL-2.0 or
  GPL-2.0 + CPE; licence in assets/licenses/41-jakarta-mail.txt and NOTICE).
- `mail/`: `MailBridge` (+ `ImapMailBridge`), `MailManager` (the ChatBackend), `MailIndex`
  (server locations and headers), `MailVault` (encrypted with the same Keystore key as the
  Google Messages session), `MailPrefs`, `MailText`, `MailCheckJob` (JobScheduler, ~15 min).
- Threads are built from Message-ID / In-Reply-To / References (the library has no Gmail X-GM
  extensions). A conversation id is a hash of the thread's first Message-ID. A message sent in a
  thread is a reply-all to its latest email; emails this app sends carry `X-LightDecoder-Tmp` so
  their copy in Sent replaces the local one.
- Screens: Gmail tab (third tab), `ui/mail/MailSetupActivity` (add account / settings),
  `ui/mail/MailComposeActivity` (the Gmail tab's + button). No reactions or quote-reply for email.
- Deleting or archiving here is local only (Gmail is not changed); reading marks \Seen in Gmail.
- **Not yet tested against real Gmail** (the build container cannot reach IMAP/SMTP); all tests
  use `FakeMailBridge`.

## 0.4.3
- Catching stickers from other apps' notifications is switched off: the listener is not declared
  in the manifest and the home screen card and its menu options are gone.

## Done in the previous session
- **WhatsApp as a second service: finished.**
  - `WaService`: the foreground service (notification on the "WhatsApp link" channel with Disconnect; stops
    itself without a link, without "stay connected", or while its notification cannot be seen).
  - Wiring: `BootReceiver` (WhatsApp's own "start automatically"), `ReconnectReceiver`
    (`ACTION_WA_RECONNECT`), `NotificationBlockReceiver`, and `LightDecoderApp` (screen shown /
    app in background, for reconnects and for not staying "online"). The WhatsApp manager is only
    created there when the user wants WhatsApp connected.
  - `WaSetupActivity` (+ `WaSetupModel`): disclosure (unofficial client, ban risk, what is stored),
    the user's number, the 8-character pairing code (large, copyable, kept out of screenshots), or a
    QR code (ZXing core, Apache-2.0, added to the licence bundle and NOTICE). Linking only finishes
    when the user confirms on their phone; leaving the screen abandons an unfinished attempt.
  - `WaStatusActivity`: state, account, device name, Stay connected / Start automatically / Notify,
    battery exemption, Disconnect, Unlink (keep or delete the archive), delete a kept archive, log.
- **Pictures:** tapping a picture in a thread opens `PictureGalleryActivity`: full screen and dark,
  pinch / double-tap zoom and pan (`ZoomImageView`), swipe between all pictures of the conversation,
  tap to hide the bars, Share, and "Save, details and effects" (the old `ViewerActivity`).
  Videos and other files still open in another app.
- **Sending pictures:** `chat/AttachmentPrep` runs before an attachment is queued (both services):
  HEIC/HEIF becomes JPEG (PNG when transparent; animated HEIC is left as it is), and photos over
  4096 px or 8 MB are scaled down. A screen test sends a picture with text from the thread end to end.
- **Swipe to reply** works like Google Messages: the bubble follows the finger a short way, springs
  back into its place, and the reply bar opens on release (before, a completed swipe left the
  message off screen). The keyboard opens for the reply.
- Version 0.4.0 (versionCode 4).
- **Message notifications are on by default** for both links (each has its switch in its link
  settings and its own channel; Reply and Mark as read). They arrive while the link is connected.
- **Search fix:** opening search in the conversation list no longer rebuilds the toolbar menu, which
  collapsed the search field straight away (`ConversationsActivity.refreshMenu`).
- Fixed tests from the previous session that were written against placeholders, or that drove
  screens in ways Android never does (`ServiceTabsTest`).
- Tests added: `WaRuntimeTest`, `WaServiceTest`, `WhatsAppLinkScreensTest`, `PictureGalleryTest`.

## How to build here
The cloud environment "LightDecoder" allows `dl.google.com` (Android SDK) and `gcp.mirrors.maven.org`
(Robolectric's runtime jars). Then:
```
# Android SDK in /opt/android-sdk: cmdline-tools, then
sdkmanager "ndk;28.2.13676358" "cmake;3.31.6" "platforms;android-36" "build-tools;35.0.0"
git submodule update --init --depth 1
export ANDROID_HOME=/opt/android-sdk GOTOOLCHAIN=go1.26.11
./gradlew :app:testDebugUnitTest :app:assembleRelease :app:lintDebug
cd gmbridge && go test -race ./...
```
Never build with `-x :app:buildGoBridge`.

## Hard product rules (both services)
1. Linking is never automated: the user confirms on their own phone.
2. A visible foreground notification with Disconnect is shown while connected; Unpair/Unlink is always available.
3. Everything stays local and is excluded from backup.
4. Logs never contain message text, names, numbers, JIDs, codes or keys.

## Known open points
- Nothing has been tested on a real phone against real Google or WhatsApp servers.
- Using WhatsApp and Google Messages through unofficial clients is against their terms; accounts can be banned.
- The binding contracts of the multi-service work are kept in `docs/handover/`.
