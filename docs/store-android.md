# Negozio Android v1 · CP16

La build di prova usa Store v1 e Catalogo v1, OpenAPI 1.0.0.
Gli [esempi condivisi](../app/src/test/resources/store/store-v1.examples.json)
corrispondono a `docs/store-v1.examples.json` nel backend. Le date sono
fisse, con un orologio coerente nelle prove. Il manifesto di passaggio
del backend identifica la coppia verificata.

## Disponibilità e isolamento

La release parte da **Prossimamente**. Il solo parametro Remote Config
`store_v1_enabled` deve provenire da remoto con valore `true`. È distinto
da `store_enabled` della beta. Nessuna configurazione è stata pubblicata.
Una nuova attivazione all'avvio o al ritorno in primo piano chiude
temporaneamente la vista. L'intervallo minimo fra i fetch è di 15 minuti.
È previsto anche l'ascolto degli aggiornamenti in primo piano. Valore assente,
errore e timeout mantengono chiuso il Negozio. Il mercato è IT, la valuta EUR.

Le letture e i [clic facoltativi](store-clicks.md) usano esclusivamente
`https://api.mylenses.app/v1/store/`. Ogni richiesta invia
`X-Firebase-AppCheck` senza Bearer, redirect, log HTTP o cache su disco.
Per tutte e sette le operazioni è obbligatorio anche `X-Store-Contract: 1`.
La risposta deve confermarlo una sola volta, anche su 304 e 409.
Il vecchio pilota condivideva il prefisso. Senza conferma il client
scarta la risposta e la cache, chiude la vista dei prezzi e non riprova
con un altro protocollo.

La release usa Play Integrity. Al primo 401 il client ritira subito prezzi
e collegamenti e svuota la cache. Consente un solo rinnovo forzato
dell'attestazione per l'intero caricamento. Se il diniego riguarda una
lettura successiva al mercato, dopo il rinnovo si verificano nuovamente
anche le pagine precedenti. Un diniego ricevuto durante il confronto
resta vincolante anche se si chiude la scheda o si cambia formato.
Il catalogo richiede
`mode=catalog` e `publishable=true`. La sospensione lato server prevale
sull'abilitazione del client.

Il debug usa soltanto una demo locale. Identità e prezzi sono sintetici,
`mode=offline` e `publishable=false`. Nessun collegamento, clic, accesso
Remote Config o richiesta App Check del Negozio. I test HTTP intercettano
le richieste prima del DNS. Solo in `androidTest`, `StoreProbeWire` permette
al banco del backend di intercettare le letture con un token sintetico.
Usare solo un emulatore isolato, nessuna rete attiva e il canale locale
`adb reverse` tra `127.0.0.1:18431` e la porta omonima del banco.
Viaggiano percorso, parametri, conferma richiesta e validatore del client.
La credenziale resta sul dispositivo. Rimuovere il canale a fine prova.
Non esiste un indirizzo configurabile nella release. Il resto dell'app
e le scorte rimangono
indipendenti dalla disponibilità del catalogo.

## Una revisione per elenco, dettaglio e confronto

`ShopViewModel` affida a `ShopRead` un singolo tentativo con stato privato.
`StoreRepository` serializza le richieste di rete. Una risposta non valida
non può completare una lista parziale.

| Lettura | Verifica |
| --- | --- |
| `markets` | Stato, revisione, mercato e valuta della vista. Prima di aprire un link specifica anche `revision` |
| `products?market=IT&include=prices&limit=100` | Prima pagina senza revisione richiesta. Caricamento completo delle successive con `offset` e `revision` restituiti dal server |
| `products/{id}` | Stessa revisione e anagrafica, senza prezzi |
| `products/{id}/offers` | Stessa revisione, confezione e quantità. Tutte le pagine prima di scegliere il formato per UUID |
| `filters` e `deals` | Supporto nel client dati. I confronti richiedono `revision` fin dalla prima richiesta |

L'identità è l'UUID della variante, identico a `id`. Il modello ha un
UUID distinto nella struttura del contratto. Una scelta conserva
`format_id`, lenti per scatola e numero di scatole. Le opzioni di pari
misura restano separate. La mancanza di un punto vendita o di una
combinazione non modifica le scorte o le preferenze.
I filtri esistenti operano sui dati completi. Marche e modelli sono
ricercati soltanto in memoria. Durate trimestrali e annuali rientrano
in **Altro** con la cadenza esatta indicata sulla scheda.

Un 409 o una revisione discordante interrompono il tentativo. L'app
rimuove la vista e riparte una sola volta dal mercato e dalla prima
pagina, anche se il conflitto nasce sul dettaglio o sul confronto.
Una selezione viene ripresa solo se i suoi identificatori e la quantità
coincidono ancora. Un secondo conflitto lascia la schermata senza prezzi
e consente **Riprova**. I codici 429 e 503 non generano nuove letture
automatiche. L'eventuale `Retry-After` vale anche svuotando la cache.

## Cache, scadenze e sospensione

- La cache privata in RAM contiene al massimo 12 corpi con ETag.
  Mercato, dettaglio, ricerche testuali e risposte `no-store` ne sono
  esclusi. Le risposte sono sempre riconvalidate. Un 304 richiede lo
  stesso ETag inviato per la stessa richiesta e un corpo ancora valido.
  Il validatore deve essere un singolo valore esplicito tra virgolette,
  anche debole. Il carattere jolly `*` e le liste restano esclusi.
  Senza corrispondenza si prova una volta senza condizione. Un errore
  finale o un diniego svuota la cache. Nessun recupero offline dei prezzi.
- Ogni 200 e 304 richiede un solo `X-Store-Ttl-Ms` valido fino a 30.000 ms.
  L'app somma il valore al tempo monotono letto prima di avviare quella
  richiesta, includendo l'attesa dell'attestazione e del trasporto. Conserva
  il limite più vicino fra tutte le pagine e il dettaglio. Anche il corpo
  in cache scade secondo il tempo monotono, già durante una richiesta
  condizionale. Un 304 ricevuto in tempo può ridurre il limite. Aprire, cambiare
  o chiudere un formato non estende la vita dell'elenco.
- Con oltre 10 secondi residui il rinnovo inizia 10 secondi prima del
  limite e verifica nuovamente tutti i dati in uso, compresi dettaglio
  e venditori. Il mercato da solo non rinnova i prezzi. Un timer indipendente
  toglie la schermata se un controllo rimane sospeso. Alla scadenza senza un
  controllo in corso si chiude la vista e si effettua una nuova lettura.
  In pausa si annullano le letture e si eliminano i dati mostrati.
  Il ritorno in primo piano richiede una nuova lettura anche dal sito esterno.
- La scadenza UTC della revisione e i limiti di verde, offerta e promozione
  restano vincolanti. Un'offerta gialla è visibile fra i venditori con stato
  testuale e data. Il miglior prezzo richiede un totale verde con spedizione
  nota, anche da un solo operatore. I prezzi rossi sono esclusi. Si mostra
  l'importo merce dell'intero carrello senza riapplicare lo sconto.
  Spedizione nulla indica una stima assente, zero indica consegna gratuita.
  Lo storico mostra ultimo importo merce e minimo giornaliero nei 30 giorni
  UTC della vista. I giorni assenti interrompono la linea.

## Siti dei venditori

Al tocco la release invia `GET markets?revision=<revisione visibile>`.
Serve una risposta valida per quella stessa revisione e lo stesso mercato.
Subito prima di aprire il link, l'app ricontrolla accesso, scadenza, confronto,
venditore, variante, formato, lenti e numero di scatole. Una lettura
interrotta, la chiusura del confronto, un cambio di quantità o un diniego
impediscono la visita. Un conflitto può ricaricare il catalogo una volta.
Per visitare il sito serve sempre un nuovo tocco. La verifica può
anticipare la scadenza della scheda anche se il browser non si apre.
La visita richiede HTTPS, l'unico host esatto autorizzato in
`allowed_domains` per quella vetrina e un percorso prodotto valido.
Credenziali, porte, query, frammenti, percorsi non canonici, URL assente
o registro ambiguo disabilitano l'apertura. Android riceve il solo URL
con `ACTION_VIEW`. La normale visita resta esterna all'app.
Verificare la disponibilità della propria gradazione sul sito del venditore.
Nessuna prescrizione viene richiesta o inviata.

## Collaudo ripetibile e ritorno

1. Eseguire `./gradlew --offline :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
   e compilare la variante release con `:app:compileReleaseKotlin`. Per
   le sole prove del Negozio selezionare `sr.app.mylenses.utils.data.store.*`
   e `sr.app.mylenses.ui.shop.*`. I test simulano anche rete lenta,
   scadenza durante la lettura, 304, diniego e conflitti ripetuti.
2. Installare il debug e il relativo APK di test solo su emulatore di prova
   isolato. Eseguire `StoreClientTest`, `ShopAccessTest`, `ShopHistoryTest`,
   `ShopNavigationTest`, `StocksSheetTest`, `FavoriteCardsTest` e
   `FavoritePreferencesTest`. Per la prova di aggiornamento usare una
   copia distinta e seguire [Preferiti e scorte](store-preferiti.md).
3. Nella demo aprire **Aria Daily** di Luma. Controllare i formati da
   30 e 90 e la scelta di due scatole da 30. Nel confronto verificare
   data, stato, invito a controllare la gradazione e assenza di collegamenti.
   Iris mostra un intervallo mancante, Corallo un prezzo costante e
   Laguna una sola osservazione gialla. Salvare la confezione da 30 e
   verificarla in **Preferiti**. Per controllare il link senza uscire dal
   banco usare `ShopViewModelTest` con apertura intercettata, prima valida
   e poi negata. `ShopAccessTest` disattiva il negozio durante il confronto.
   Controllare che Home e le quantità personali siano ancora accessibili.
   Tornare in primo piano e verificare
   che il confronto precedente sia stato rimosso. `ShopAccessTest`
   ripete il ritorno con diniego, il recupero dopo il secondo conflitto e
   la rimozione delle schede durante un rinnovo bloccato.
4. Per il ritorno fermare il Negozio di prova. Ripristinare la build
   precedente compatibile con il suo spazio dati senza cancellare i dati
   globali. Controllare i vecchi preferiti collegati e le quantità personali.
   Lasciare `store_v1_enabled` disabilitato. Nessuna pubblicazione o attivazione reale
   è parte di questa prova.

## Versioni indipendenti ed eccezioni conservate

Il nome del DataStore dei [preferiti](store-preferiti.md) identifica lo
schema locale e rimane separato dalla beta. La fixture `mobile.json`
riproduce il rifiuto del vecchio pilota. I contrassegni storici
`release-notes/*/store-pilot.md` proteggono la distribuzione.
La versione dell'app, Room, il contratto editoriale `/v2/content/curiosities`,
l'API Android Publisher negli script Play e i nomi dei rami Git seguono
ciascuno la propria numerazione. Nessuna modifica alle scorte, ai backup,
alle impostazioni, alla firma o ai flussi di pubblicazione.
