# MarketBoard — DJIA / Nasdaq / S&P 500 / VIX / DXY / 10Y dashboard

> **This is the `local-server` branch:** a Python server that hosts the dashboard on your local network and fetches
> the market data itself, so no outside proxy is needed. The GitHub Pages version is on the `main` branch
> (https://jestersdevils.github.io/MarketBoard/).

A full-screen web dashboard (originally an Android tablet app) that shows the Dow Jones Industrial Average, Nasdaq Composite,
S&P 500, CBOE Volatility Index (VIX), U.S. Dollar Index (DXY) and the 10-year U.S. Treasury yield (^TNX)
through the trading day: last price, point and % change, an intraday chart from 9:30 to 4:00 ET
with the previous close marked, and the day's low and high. In the evening it also shows the Nikkei 225, Hang Seng and Nifty 50.

## Run it on your local network
Needs Python 3.9 or newer (https://www.python.org/downloads/). No packages to install.

1. On the computer that will host it, run `python server.py` in this folder (or double-click `start-marketboard.bat` on Windows).
2. It prints the addresses to open, for example `http://192.168.1.20:8000/`. Open that on any tablet, phone or PC on the same network.
3. The first time, Windows may ask whether Python can use the network. Allow **Private networks**.

Options: `--port 8080` to change the port, `--host 127.0.0.1` to allow only this computer.

How it works: `server.py` serves the page in `docs/` and answers `/api/proxy?url=...` by fetching the Yahoo Finance chart
URL itself (only Yahoo chart URLs are allowed). Responses are cached for 10 s, so several screens share each request.
Keep the host computer awake (turn off sleep in Power settings) while you want the board running.

On the screens: press ⛶ for full screen. The page asks the browser to keep the screen awake, but browsers only allow
that on `https://` pages or `localhost`, so on a tablet also set the screen timeout to Never (or use the device's kiosk mode).
Polling stops while the tab is hidden and restarts when it's visible again.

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
