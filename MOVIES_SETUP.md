# Movies screen setup (TMDB key)

The Movies screen gets its data from TMDB (themoviedb.org). It needs a free key.

1. Make a free account at https://www.themoviedb.org and open Settings > API.
2. Copy the **API Key (v3 auth)**. (The long "API Read Access Token" works too.)
3. In your GitHub repo: Settings > Secrets and variables > Actions > New repository secret.
   Name: `TMDB_KEY`   Value: the key. Then run the build again.

For a local build use: `gradle assembleDebug -PtmdbKey=YOUR_KEY`

Without a key the Movies screen still opens and shows "Movies isn't set up yet"; My List works either way.

TMDB asks apps to show this notice (the movie page already does):
"This product uses the TMDB API but is not endorsed or certified by TMDB."
Where-to-watch data is provided by JustWatch.

Movies only shows information, posters, trailers (YouTube) and where a film is legally available.
It does not download or stream movie files.
