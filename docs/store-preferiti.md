# Preferiti e scorte nel Negozio

## Salvare e confrontare una confezione

Tocca il cuore sul modello in **Catalogo** e scegli una o più confezioni.
Puoi salvare anche il formato aperto nel dettaglio. In **Preferiti** trovi la
variante e il numero di confezioni che hai scelto. Due scatole da 30 e una da
60 sono scelte diverse. Puoi rimuovere un preferito anche quando il prodotto
non è disponibile.

Il confronto usa il catalogo appena verificato. Il miglior prezzo richiede
una verifica verde e un totale con spedizione nota. Se il formato è ancora
disponibile, puoi aprire il confronto anche quando manca il miglior prezzo.
Controlla la disponibilità della tua gradazione sul sito del venditore.

Ogni preferito conserva l’UUID della variante ottica, l’UUID del formato,
le lenti per scatola e il numero di scatole. Un cambio di nome lascia valida
la scelta. Un formato diverso, anche con lo stesso nome e la stessa quantità,
richiede un nuovo salvataggio. Si può seguire un rinvio esplicito in
`aliases` della revisione corrente solo se la destinazione è unica e coincidono
variante, lenti per scatola e numero di scatole. Il confronto usa l’ID attuale.
L’ID salvato resta quello originario, così la separazione successiva di due
formati ripristina la scelta. Se più preferiti confluiscono nello stesso
formato, rimuovili singolarmente da **Preferiti**.

## Promemoria facoltativo

**Mostra con scorte basse** è disattivato inizialmente. Attivalo sul formato
che vuoi ricordare. La scelta sostituisce un eventuale collegamento precedente.
Da quel momento, nel Negozio, l’app legge il totale delle singole lenti
salvato nelle Scorte. Con 0, 1 o 2 lenti mostra l’avviso sul formato scelto.
Il totale riguarda tutte le lenti perché le scorte non distinguono i modelli.

Disattivare il collegamento o rimuovere il preferito collegato interrompe la
lettura delle scorte. Il Negozio non aggiorna mai le quantità, nemmeno dopo
una visita al venditore. Non sono previste notifiche o avvisi sui prezzi.

## Dati locali e separazione della beta

Il file DataStore `noBackupFilesDir/shop-favorites-v3-IT.preferences_pb`
usa le chiavi `formats-v3-IT` e `linked-v3-IT`. Il numero identifica lo schema locale indipendente
dal contratto Store v1. Oltre alle identità e alle
quantità commerciali, conserva il nome e la marca per riconoscere una scelta
anche offline. Il promemoria conserva solo la chiave del preferito. Prezzi,
URL, quantità personali e prescrizioni restano fuori dal file. Il promemoria
resta sul dispositivo. Per verificare i prezzi delle sole righe visibili,
il Negozio riusa le schede valide della revisione corrente e invia a MyLenses
gli UUID mancanti in gruppi di massimo 25. Le richieste restano separate
dalla ricerca nel catalogo e dai suoi filtri. Non contengono il totale delle
scorte, il collegamento al promemoria o il nome locale del preferito.

Le scelte salvate restano leggibili durante il caricamento. Un errore permette
di riprovare. Una risposta che segnala esplicitamente l’assenza della variante
si distingue da una scheda in cui è stato ritirato solo il formato. In entrambi
i casi il preferito e il suo collegamento restano invariati.

Il negozio conserva le scelte già salvate nel file v3 di Store v1.
Il vecchio file beta `shop-favorites.preferences_pb` e le chiavi `formats-IT`
e `linked-IT` rimangono separati. Al primo passaggio dalla beta a Store v1
la lista parte vuota e il promemoria è disattivato. Lo schema Room e le
scorte esistenti restano invariati. Il [contratto del Negozio](store-android.md)
descrive le altre verifiche di accesso, revisione e scadenza.

## Prova di aggiornamento su dispositivo isolato

Usare un emulatore di prova offline, senza dati personali, e due build debug
con lo stesso application ID e la stessa firma. Il pacchetto di test va
aggiornato insieme all’app. Conservare i dati durante l’installazione.

1. Sulla build precedente salvare **Aria Daily** di Luma, una scatola da
   30, attivare il collegamento alle scorte e impostare il totale a 2.
   Verificare che il promemoria compaia anche dopo la riapertura.
2. Aggiornare in sede alla build Store v1. Prima di ogni nuovo salvataggio
   verificare che la lista sia vuota e le scorte ancora pari a 2.
3. Eseguire il test strumentale qui sotto in tre processi distinti.
   Impostare `SERIALE` sul solo emulatore di prova. Per `AZIONE` usare
   in ordine `verify`, `save` e `reopen`. La prima invocazione controlla
   l’isolamento. La seconda salva e collega l’esempio sintetico del nuovo catalogo.
   La terza controlla la persistenza del nuovo promemoria. Ogni sessione
   verifica che le scorte siano ancora 2 e che il file precedente rimanga
   identico durante la prova. Senza il parametro `upgradeAction` JUnit
   salta questa prova riservata all’aggiornamento.

```sh
adb -s SERIALE shell am instrument -w -e class sr.app.mylenses.ui.shop.FavoritePreferencesTest#verifyIsolatedUpgrade -e expectedStocks 2 -e upgradeAction AZIONE sr.app.mylenses.test/androidx.test.runner.AndroidJUnitRunner
```

4. Aprire **Preferiti**, controllare il promemoria e aprire il confronto.
   Disattivare il collegamento. Verificare il totale nella schermata
   **Scorte**. Deve restare 2 anche dopo la rimozione del preferito.

Per il ritorno chiudere il Negozio e reinstallare in sede la build debug
precedente compatibile. Verificare il suo preferito originale, il collegamento
e le 2 lenti. Evitare disinstallazione e cancellazione dei dati dell’app.
Se il dispositivo rifiuta l’aggiornamento, fermare la prova e conservare
i dati dell’installazione isolata.
