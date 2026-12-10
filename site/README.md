# OSRS Outcasts Bingo website

The website lives in `docs/` and is served by GitHub Pages. It has two parts:

- **Live board**: paste a `BINGOLIVE:` code from the plugin (or open a link like
  `https://coldburn23.github.io/outcasts-bingo/?join=BINGOLIVE:...`) to watch the clan's board in real time:
  XP, kills, drops, ticked squares, pets, standings and proof screenshots. It only reads the board; progress comes
  from players running the plugin.
- **My own board**: build and track a board without the plugin. It saves in your browser, and `BINGO2:` board codes
  move boards between the site and the plugin.

## Changing the site

Edit `site/template.html`, then run `python3 site/build.py` from the repo root. The build copies the plugin's
`tasks.json` and `bosses.json` into `docs/index.html`, so re-run it whenever the task list changes.

## Using your own domain

1. Buy a domain from any registrar (Namecheap, Cloudflare, Porkbun, and so on).
2. In this repo on GitHub open **Settings > Pages**. Under **Custom domain** type your domain, for example
   `bingo.yourclan.com`, and press **Save**.
3. At your registrar, add a DNS record:
   - for a subdomain like `bingo.yourclan.com`: a **CNAME** record named `bingo` pointing to `coldburn23.github.io`
   - for a bare domain like `yourclan.com`: four **A** records pointing to `185.199.108.153`, `185.199.109.153`,
     `185.199.110.153` and `185.199.111.153`
4. Wait for DNS to update (minutes to a few hours), then tick **Enforce HTTPS** on the same Pages settings screen.
