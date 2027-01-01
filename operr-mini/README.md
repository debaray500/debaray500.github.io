# Operr Mini — Android Browser

Complete WebView (Chromium) browser. Dark navy (#101522) + red (#F04452) design.

## Features
- Home: search bar with QR + voice, editable Speed Dial, BBC news feed with categories, data-saving strip
- Real browsing: address bar, back/forward, reload, lock indicator + site info, pinch zoom, text selection,
  JavaScript, HTML5 video/audio, fullscreen video, file uploads, website permissions (camera/mic/location),
  desktop mode, SSL warnings (never auto-bypassed), pop-up blocking, long-press link menu
- Tabs: visual cards with thumbnails, normal/private toggle, duplicate, reorder, restore closed,
  close all / close all private, memory-aware suspension after 6 active tabs, session restore
- Private: separate tabs, no history saved, session cookies + web storage cleared on close-all-private
- Downloads: own downloader with pause/resume (Range), cancel, retry, progress + speed, notifications,
  categories (All/Downloading/Completed/Failed/Images/Videos/Documents/Other), open/share/delete
- Data saving: Off/Automatic/High, image blocking, cache-first, autoplay control, large-download warning,
  Wi-Fi-only downloads, measured session data usage (TrafficStats), transparent blocked-request estimate
- Ad blocking: 114-host built-in filter list + downloadable hosts filter lists, whitelist per site, statistics
- Bookmarks: add/edit/delete, folders, search, import/export
- History: grouped by date, search, delete one, clear last hour/today/all, clear cache/cookies, offline pages
- Menu bottom sheet: new/private tab, bookmarks, history, downloads, share, find in page, translate,
  desktop site, add to home screen, bookmark, save page offline, screenshot, page QR, reader mode, print
- Settings: general, homepage, search engine (+custom), privacy, ad blocking, data saving, downloads,
  appearance (light/dark/auto, font size), tabs, website settings, notifications, accessibility, languages,
  advanced (cache/cookies/WebView version/reset), about + privacy policy
- QR scanner (camera photo + ZXing decode), QR generator, voice search, crash-safe session restore

## Build
Manual build (no Gradle): `./build.sh` — aapt2 + javac + d8, signed APK at `build/OperrMini.apk`.
Requires JDK 17 + Android SDK build-tools 35 + ZXing core jar (paths in build.sh).

## Honest limits
- Server-side compression (Opera Mini style) needs a compression proxy server; not included and never faked.
  Data saving here is on-device: image blocking, cache-first, ad/tracker blocking, autoplay control.
- Android WebView shares one cookie store; closing all private tabs clears session cookies + web storage,
  which can also sign out some normal-tab sites.
- AAB not included; APK is signed and installable. Play Store release needs bundletool + your upload key.
