# Flow v3.1.0

**Release date:** 2026-12-31
**Status:** Stable

Enjoying Flow? Consider supporting its development on [Open Collective](https://opencollective.com/flow-tube) or [Patreon](https://patreon.com/A_EDev) to help keep the app free, open source, ad-free, and improving!

## Highlights

- A separate Flow app with YouTube sign-in, for those who want it. The regular and FOSS apps stay without sign-in
- Immersive Artwork with five looks, a full screen cover, three button styles and buttons you can pick and order (#2439)
- Seven new lyrics animations, lyric colors, and a lyric line in the player (#2439)
- Autoplay on Home, bars that slide away as you scroll, and pages that follow your back swipe
- Resize the mini player with a pinch, fine scrubbing on the seek bar, and a player that can stay sound only (#2289)
- Rewind live streams up to 12 hours (#1385)
- Automatic downloads of new uploads from the channels you choose, and downloads that wait for the network and resume by themselves (#2021)
- Spotify, LibreTube and link list imports, and merging playlists (#1553, #2993, #3068, #2974)
- Podcasts, song credits, play counts and radio filters in Music (#3053)
- Play through your own Invidious or Piped server when YouTube blocks your network (#2739)
- The app is much smaller to download

## Behavior changes

- Video quality is Auto by default, so it adapts to your connection. The mini player and picture-in-picture use a lower quality, which you can turn off (#2257)
- Normalize volume is now on by default for videos and off by default for music (#2920)
- The seek bar moves from where the video is as you drag, instead of jumping to your finger. Seek bar drag in Settings switches it back (#2823)
- Autoplay plays the video YouTube picks as up next, shown first in related videos
- Tapping the audio bar opens the whole player, sound only. You can choose a control card or turning the video on instead (#2289)
- The screen stays on while the music player is open and a song plays. You can turn this off (#3019)
- The notification inbox lists new uploads from all your subscriptions, not only channels with the bell on. You can switch it back (#2392, #2525)
- Home learns from the titles of videos you watch. You can turn this off in Diagnostics (#907)
- Metered Wi-Fi and phone hotspots use your mobile data quality, which you can turn off (#2152)

## Youtube sign-in app

- Installs next to your regular Flow as its own app. Use a secondary account, since YouTube may limit accounts used in other apps
- See your YouTube home, playlists, history and notifications in Flow, and keep likes and subscriptions in sync both ways
- Write comments and chat in live streams, and switch between your channels
- What you play can be added to your YouTube history, which you can pause or clear from Flow
- With YouTube Premium, music plays and downloads at 256 kbps when quality is High (#2999)
- Your YouTube playlists, Watch Later and saved Shorts can stay in Flow after you sign out (#3069)

## Music player

- Immersive Artwork has the looks Fill, Backdrop, Reflection, Fade and Ambient, each with its own landscape layout. Choose what sits behind the art, and let the reflection follow animated artwork, with or without blur (#2439)
- Tap the cover to see it full screen with the lyric line and seek bar, or to switch to Immersive Artwork (#2439)
- A new Liquid background, and Modern, Classic or Vintage buttons (#2439)
- Pick and order the buttons under the controls, hide the Now playing title, or show the song title in the player's color (#2439, #2649)
- Animated artwork can come from Apple Music, Spotify Canvas or YouTube music videos, in your own order and quality (#2379, #2439)
- Choose the animated artwork for a single song, or keep its cover still (#2960)
- Crossfade while you seek, fade on pause and play, or add a pause between songs (#2775, #2552, #2291)
- Speed and volume swipes can be turned on separately, and music videos have their own quality setting (#2517, #2439)
- The lock screen player follows your background and button style (#2208)
- The next song starts sooner on a slow connection (#2182)

## Lyrics

- New animations: Apple Music, Braccato, Fermata, Vibrato, Marcato, Legato and Pizzicato. Cadence follows the voice more closely (#2439)
- Sung lines can follow the artwork, match the controls or stay neutral (#2439)
- An optional lyric line above the song title, and lyrics on the cover with every player background (#2439)
- Search lyrics by title and artist, and Limusic joins the sources (#2750, #2439)
- Lyrics stay sharp and scroll smoothly while you browse them (#2448)
- Fewer songs show the lyrics of another version, and Pashto, Persian and Urdu titles match more often (#2867, #2750)

## Music home and search

- A Podcasts chip with shows, saved podcasts and unfinished episodes. Episodes always continue where you left off (#3053)
- Artist pages show popular songs with play counts, the latest release, live performances, an About section and Download all for top songs (#2562)
- Endless radio mixes in similar songs and has filters such as moods, decades and genres
- Select two songs to start a radio that mixes both
- Song credits show who performed, wrote and produced a song
- Albums and playlists show their description, and search has See all for every type of result
- Liked music comes first in Your playlists, with a switch to hide it (#2359)
- Similar to what you play works for everyone, without a Last.fm account
- Song recognition is quicker, and can identify the song in an audio or video file (#2803, #2750)

## Video player

- Pinch the mini player to any size, and pull it back from the screen edge by its tab
- Pull up while dragging the seek bar for a strip of frames to scrub through, and seek swipes show the frame you will land on
- Pinch in fullscreen to fill the screen or make the video smaller than it, and choose the size videos start in (#2590, #2753, #2990)
- Swipe with two fingers to change speed, or slide sideways while holding the video (#2239, #2477)
- Choose and reorder the buttons under a video, show only their icons, and add a row of them in fullscreen (#2327, #2588, #2842)
- Save the frame on screen as a picture (#2522, #3033)
- Stable volume evens out loud and quiet parts, and videos have their own audio quality setting (#3020)
- Playback adapts better to your connection, and the next video in a queue starts loading early
- Remember video quality, a 30 fps limit, AV1 on devices without hardware support, and data use per quality (#2178, #2260, #2942, #1519)
- Rewind on resume jumps back a few seconds after a long pause (#2731)
- Captions follow the audio track, can sit in a box, and can be moved to the top of the screen (#2752, #2584)
- Choose how fast controls appear and the player opens, plus slimmer seek, volume and brightness indicators (#2254, #2068)
- SponsorBlock can start every video with skipping off (#1925)
- Hold Space or K on a keyboard to play faster (#2268)
- Ambient mode follows the video more closely and has a Smooth or Responsive motion

## Picture-in-picture and notifications

- The picture-in-picture window has Replay and Retry, and optional rewind and forward buttons (#1119)
- The video keeps playing smoothly while the window opens and resizes, also for Shorts
- Choose the extra buttons in the media notification, including rewind and forward for videos (#2893, #2996)
- Turn off Shorts or live alerts for single channels, or alerts for scheduled streams (#3072, #3073)

## Watch page and comments

- Hashtags above the title, music credits, and cards for videos linked in the description (#2665)
- Related videos keep loading as you scroll and include playlists, Mixes and Shorts, with a switch to hide them
- Share opens one sheet with a start time, recent apps and Copy link, and videos can open in another player (#2589, #2733)
- Replies are drawn as threads, with the creator's replies and hearts marked
- Search comments and save them on your device (#2994, #2646)
- Choose if a tap on a name in the comments opens the profile (#2957)
- Videos YouTube refuses to play now say why

## Live streams

- Preview frames while you scrub back, and a LIVE badge that shows how far behind you are and takes you back
- Viewer and like counts stay current while you watch (#2817)
- Live chat can keep loading while it is closed, and opening it shows what you missed right away (#3058)
- Premieres and scheduled streams start by themselves once they are live

## Shorts

- Captions, search, a description and the playback mode in the Shorts player (#2377, #2707)
- Shorts can play once and stop with a replay button (#3101)
- Auto quality adapts to your connection, and Shorts from links start right away

## Home and recommendations

- Autoplay on Home plays the video you stop on, muted, right in the feed. It is off by default
- With no connection, Home shows your last feed or your downloads, and tells you when you are back online
- Mark as repetitive gives a subject a break for a few days without changing your taste (#1388)
- All interests in Your taste lets you boost, remove or block what Flow learned, and Stay close to my interests keeps Home narrower
- Recommendations follow what you really watch: interrupted and autoplayed videos count less (#907, #2563)
- Undo Not interested, I like this and Mark as watched (#2599)

## Subscriptions, channels and search

- Live streams stay at the top of Subscriptions, and upcoming ones are listed by how soon they start (#2837)
- Refresh Subscriptions only when you pull or tap the tab, and hide channel groups (#2574, #2748)
- Show only watched or unwatched videos on a channel, and open channels on the Videos tab (#2175, #2281)
- Hide members-only videos everywhere (#2575)
- Search says when YouTube corrected your query, and can search for exactly what you typed
- Swipe in Explore to change category. Podcasts, Shopping, Originals and Courses are new, some only in certain countries (#2216)
- Posts have tappable links and picture polls, and you can save their images (#2618)

## Downloads

- New songs and videos in a downloaded playlist can download by themselves (#2183)
- Choose the audio quality of video downloads, and a quality or Audio only for a whole playlist (#3104, #2617)
- Downloads keep their chapters, and you can switch to an online quality while watching one (#2546)
- Flow picks a quality your device plays smoothly, checks for free space first, and long queues keep going in the background
- Playback comes first, so what you watch or play no longer stutters while downloads run

## Library and playlists

- Merge several playlists into one, without duplicates (#2974)
- Choose a playlist cover from its videos or use your own image (#2734)
- Copy a YouTube link to your playlist, and save the whole video queue as a playlist (#2771, #2995)
- Import Spotify playlists from an Exportify file, a text file of YouTube links, or your LibreTube history (#1553, #3068, #2993)
- Opening a video from History brings back the playlist it was played from
- History has an Unfinished chip, and videos can count as watched from 70 percent (#2844, #2745)
- Long YouTube playlists open sooner, load as you scroll and play all the way through
- Repeat all in the video queue, and an optional queue button on the mini player (#941)

## Local media

- Browse by album or artist, mark favorites, and pick which folders show (#2750, #2784, #2771)
- Local media can be a tab in the navigation bar (#2496)
- Choose the audio track of a video file (#3029)
- Files you play from your device count in your recap (#2854)

## Profiles and linked devices

- Up to 20 profiles, each with its settings behind a cog (#2303)
- Open Flow in a profile from the app icon or a home screen shortcut (#2446)
- Open a video in another profile, or save it to that profile's Watch Later (#2989)
- Recap and Digital wellbeing count the time on your linked devices (#2675)
- Syncing with a WebDAV folder or server explains what went wrong (#2233)

## Appearance and settings

- Full width cards, small thumbnails, and playlist cards colored by their cover (#2813, #2769)
- Optional blur behind the bars, a bouncy tab highlight, and a bar that takes the music player's colors (#2186, #2439)
- Drag along the bottom bar to change tabs, and choose what tapping the open tab does (#2186, #2678)
- 14 new app icons (#2683)
- Choose how loading placeholders move, and keep animations when the system turns them off (#2393, #2643)
- Choose which YouTube client Flow asks first for video streams (#2235)
- DeArrow can change titles only (#2841)
- Open Search without the keyboard, hide the notifications button, and stop the update page opening at launch (#2304, #2773, #2549)
- See which AI channels and artists were hidden, and report one from under the video (#2181, #2518)
- Send your listens to your own webhooks, and customize your Discord status (#2209, #2671)
- Certificates you installed for school or work Wi-Fi now work (#2284)
- Less memory, battery and data use across the app (#2204)

## Android tv

- Smoother playback on older TVs: automatic quality stops at 1080p on low memory devices (#2311, #2205)
- Settings leaves out touch-only options, and player panels take less of the screen
- Fix the playback error buttons and the device linking codes on TV (#2189, #2192, #2799)
- Fix queued videos stuck on loading, and Shorts from search and History not playing (#2788)

## Fixes: playback

- Fix videos and Shorts loading forever when a YouTube server can't be reached. Another one is tried, then Retry shows (#2965)
- Fix made for kids videos not playing on some networks (#2585)
- Fix a temporary YouTube block showing as Sign-in required and hiding the video (#2188)
- Fix holding for 2x speed stopping when your finger moves (#2185)
- Fix fullscreen turning on by itself on tablets and in split screen, and minimizing turning the screen (#2660, #2652, #2316)
- Fix comments and live chat beside the video on tablets, and panels covering 4:3 and square videos (#2659, #2661, #2373)
- Fix auto-generated captions that YouTube refuses to load, and translated captions, transcripts and subtitle downloads coming up empty (#2375, #1369)
- Fix a speed picked for one video carrying over to the next when Remember playback speed is off (#2802)
- Fix the video queue being lost after a restart or after closing the mini player (#1117, #2991)
- Fix videos opened from the Continue watching widget or History starting from the beginning (#2737)
- Fix videos losing their place when you pause and close Flow right after, or resume from the notification (#3110)
- Fix music going silent after a pitch change, and short drops where a crossfade ends (#2586, #2450)
- Fix endless radio stopping while Shuffle is on, and casting stopping after a song with the screen locked (#2883, #2891)
- Fix Spatial sound adding an echo, and dubbed or downloaded audio playing at the wrong volume (#1980)
- Fix headset buttons being ignored while a song loads
- Fix the song title no longer scrolling after a tap on the seek bar, and the music notification missing the Flow icon (#2180, #2285)
- Fix player buttons sitting under a camera cutout (#2749)
- Fix Close app when the sleep timer ends leaving Flow running (#2945)

## Fixes: browsing

- Fix wrong view counts and dates when the app is not in English, and missing view counts on Shorts (#3071, #3030)
- Fix original titles missing in related videos, the queue, downloads and notifications (#2676, #3098)
- Fix comment sorting: Top, Newest and Oldest follow YouTube's order (#2176)
- Fix Load more replies in Shorts comments, and comments jumping to the top after minimizing to the audio bar (#2992, #2865)
- Fix LIVE badges on ended streams, and missing video lengths in Subscriptions (#1384, #2573)
- Fix old uploads being announced as new, and channel groups dropping older videos (#2677, #2748)
- Fix the same subject filling Home, and started videos coming back as recommendations (#2102, #2735, #2563)
- Fix search on a channel's Playlists tab, and pull to refresh on Music (#2476, #2420)
- Fix Don't show this channel on collaborations. It now asks which channel to hide (#1924)
- Fix some searches showing no results because of YouTube's age check (#2231)
- Fix Shorts links ignoring the turned off Shorts player (#2539)
- Fix thumbnails staying blank after you come back to Flow (#2708)
- Fix lyric lines overlapping, scrolling past the end, or splitting words with spaces (#2422, #2449, #2282)
- Fix songs played in Deep Flow showing up on the Music home (#2889)

## Fixes: library and downloads

- Fix saved playlists showing 0 tracks or keeping only part of their songs, and albums stopping at 200 songs (#2972)
- Fix some YouTube playlists opening as empty (#3010)
- Fix songs YouTube Music moved to a new link not playing from your likes and playlists (#2306)
- Fix imported playlists: names ending in "videos", missing titles, and sorting by date added (#2360, #2801, #2326)
- Fix video downloads failing at the end on Android 11 and older (#2986)
- Fix failed downloads not saying why, and starting over after running out of space (#2550)
- Fix audio-only downloads ignoring the music folder (#2720)
- Fix downloads missing from Local media on Android 8 to 10 (#2689)

## Fixes: app

- Fix crashes when shuffling a long queue, looping a song, starting music, opening a long History and choosing a folder (#2378, #2591, #2283, #2704, #2836, #3054)
- Fix crashes when swiping back from a menu, removing a saved playlist and showing some covers (#2190, #2232, #2706)
- Fix System UI crashing on Android 11, and the screen locking on some Android 12 tablets when a song starts (#2160, #2553)
- Fix syncing large libraries running out of memory, and syncing on Android 10 and older (#2497, #2674)
- Fix removing a linked device when two share a name, and tell the removed device right away (#2184)
- Fix automatic backups running out of memory on large libraries (#2258)
- Fix SOCKS5 proxies with a password, and casting and device sync ignoring the proxy (#2651, #2739)
- Fix the navigation bar highlighting the wrong tab, and tab labels showing in landscape when turned off (#2678, #3075)
- Fix app updates failing without saying why (#2750)
- Fix Open in YouTube with other YouTube apps (#2922)
