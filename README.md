# MarketBoard — DJIA / Nasdaq / S&P 500 / VIX / DXY / 10Y dashboard

**Live site:** https://jestersdevils.github.io/MarketBoard/

A full-screen web dashboard (originally an Android tablet app) that shows the Dow Jones Industrial Average, Nasdaq Composite,
S&P 500, CBOE Volatility Index (VIX), U.S. Dollar Index (DXY) and the 10-year U.S. Treasury yield (^TNX)
through the trading day: last price, point and % change, an intraday chart from 9:30 to 4:00 ET
with the previous close marked, and the day's low and high. In the evening it also shows the Nikkei 225, Hang Seng and Nifty 50.

## Web app (GitHub Pages)
The site lives in [`docs/`](docs/) as plain HTML, CSS and JavaScript with no build step. GitHub Pages serves it from the
`docs` folder of the `main` branch. To run it locally, serve that folder (for example `python -m http.server -d docs`).

- **Keep it on screen:** press ⛶ for full screen. The page asks the browser to keep the screen awake (Wake Lock API).
  On a phone or tablet you can also use "Add to Home screen" to open it full screen like an app.
- **Polling** stops while the tab is hidden and restarts when it's visible again.

### Data proxy (required)
Yahoo Finance's chart endpoint doesn't send CORS headers, so a browser can't call it directly. Requests go through a proxy:

1. In the Cloudflare dashboard choose **Workers & Pages > Create > Create Worker**, paste [`proxy/worker.js`](proxy/worker.js)
   and press **Deploy**. The free plan is enough. The worker only forwards Yahoo chart URLs.
2. Open the site, press ⚙ and enter `https://<worker-name>.<your-subdomain>.workers.dev/?url=`.
   The setting is saved in that browser. You can also pass it once in the address:
   `https://jestersdevils.github.io/MarketBoard/?proxy=<url-encoded proxy URL>`.

With no proxy set, the page tries a few free public CORS proxies. They are often down or rate-limited.

## Android app
The original Kotlin / Jetpack Compose source is still in `app/`. The sections below describe it.

## Behaviour
- Refreshes every 15 s around the clock (including pre-market, after hours, nights and weekends).
- From 6:00 PM to 9:15 AM ET the Dow, Nasdaq and S&P 500 cards show the futures-implied open: the index's last close
  moved by the % change of its futures (YM=F, NQ=F, ES=F) since the cash close. Nasdaq uses Nasdaq-100 futures as a proxy
  for the Composite. The card is labelled "Implied open", and its chart and O/N low/high cover the period since the close.
- Status chip shows Pre-Market / Market Open / After Hours / Closed. If no stock index has printed for 20 minutes during
  regular hours (a holiday or an early close), the chip shows Closed.
- Landscape shows the three stock indices in a top row and VIX / DXY / 10Y in a bottom row; portrait stacks the
  stock indices with VIX / DXY / 10Y side by side underneath. Cards too short to fit everything hide the Prev Close / Low / High row.
- From 6:00 PM to midnight ET the bottom row rotates every 10 s between VIX / DXY / 10Y and Nikkei 225 / Hang Seng / Nifty 50
  (`^N225`, `^HSI`, `^NSEI`). Outside that window the Asian indices are neither shown nor fetched. Their chart times are in ET.
- DXY trades almost around the clock, so its chart can extend beyond 9:30–4:00 ET.
- Keeps the screen awake and hides the system bars while open (swipe from an edge to show them).
- Stops polling when the app goes to the background.

## Build and install
1. Install Android Studio (current stable). Choose **File > Open**, select this `MarketBoard` folder, and let Gradle sync.
   Studio downloads Gradle 8.14.7, the Android SDK 35 and the libraries. Accept any SDK prompts.
   To build from a terminal, run `gradlew.bat assembleDebug` in this folder.
2. On the tablet, turn on Developer options and USB debugging, connect it, and press **Run**.
   You can also use **Build > Build App Bundle(s) / APK(s) > Build APK(s)**, copy the APK to the tablet and install it
   (you'll need to allow installs from that source).

## Data source
`data/YahooFinanceSource.kt` uses Yahoo Finance's public chart endpoint (`^DJI`, `^IXIC`, `^GSPC`, 1-minute bars).
It needs no API key, but it is unofficial, so it can change or be rate-limited, and its timeliness for each index is not guaranteed.
To use a licensed or vendor feed, implement `QuoteSource` and pass it to `DashboardViewModel`.

## Tablet kiosk tips
- Pin the app (Settings > Security > App pinning) so the tablet stays on the board.
- Leave the tablet plugged in. The app holds the screen on whenever it's in the foreground.
