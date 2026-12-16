# Preferiti e scorte nel Negozio

Nella versione con il pilota attivo, dopo aver scelto la consegna in Italia, apri un confronto e tocca il cuore accanto al formato. **Preferiti** mostra le confezioni salvate e permette di cercare per marca o modello. Tocca nuovamente il cuore per rimuovere il formato. Puoi farlo anche se il mercato o la scheda non sono disponibili.

Il confronto è disponibile solo se il catalogo appena caricato contiene lo stesso prodotto, con identici numero di lenti per confezione e numero di confezioni. Se il formato non è nelle pagine caricate, usa **Mostra altri risultati**. Un formato diverso non viene mai sostituito automaticamente. Ogni confronto segue le verifiche di revisione e scadenza già presenti nel Negozio.

## Promemoria facoltativo

**Mostra con scorte basse** è disattivato inizialmente. Attivalo sul formato che vuoi ricordare. La scelta sostituisce un eventuale collegamento precedente. Da quel momento il Negozio legge il totale delle singole lenti salvato nelle Scorte. Con 0, 1 o 2 lenti mostra il formato scelto sopra le offerte e il catalogo. Il tocco porta ai Preferiti. Il totale riguarda tutte le lenti, perché le scorte non distinguono i singoli modelli.

Disattivare il collegamento o rimuovere il preferito collegato interrompe la lettura delle scorte. Azzerare le scorte imposta il totale a zero e rende visibile il promemoria se attivo. Il Negozio non aggiorna le scorte, nemmeno dopo una visita al venditore. Non sono previste notifiche o avvisi sui prezzi.

## Dati locali

Il file DataStore in `noBackupFilesDir` conserva identificativo, nome, marca e formato del mercato italiano, più l'eventuale collegamento scelto. La cancellazione dei dati dell'app elimina anche questi dati. Il file non contiene prezzi, URL, conteggi delle scorte o prescrizioni.

La scheda Preferiti usa la normale lista del catalogo. Il filtro e il collegamento alle scorte restano sul dispositivo. Solo l'apertura esplicita di un confronto richiede al Negozio i prezzi per un dato formato, come nel catalogo. Nella demo i dati sono sintetici e i siti dei venditori restano disattivati.
