# Changelog

## [1.2.0] - 2027-01-02

- Interfaccia riorganizzata (piano UI suite, una app alla volta): stato sempre visibile in testa (caselle attive/archiviate, non letti, ultimo controllo, provider, notifiche) e menu "Cosa vuoi fare?" con una sezione alla volta: Caselle (prima schermata: nuovo indirizzo, controllo posta, indirizzi, ultimi messaggi, provider), Messaggi (posta unificata o per indirizzo), Codici (codici da oggetto/anteprima dei messaggi in cache pronti da copiare + estrazione locale da testo incollato; nel dettaglio messaggio resta l'estrazione dal corpo completo), Impostazioni. Barra inferiore rimossa, ingranaggio Aspetto flottante sopra la barra di sistema con pannello rapido a pressione lunga, etichette intere con bottoni/chip che vanno a capo interi a carattere grande, ricerche/filtri/testo codici in memoria cambiando sezione. Nessuna funzione rimossa; Mail.tm, credenziali cifrate e notifiche invariati.

## [1.1.3] - 2026-12-31

- Pannello rapido: pressione lunga sull'ingranaggio flottante apre tema Chiaro/Scuro/Sistema, animazioni SuiteMotion (on/off, Morbido/Fluido/Vivace) e i 4 sfondi con anteprima, con effetto immediato restando sulla sezione corrente. Chiusura con tocco fuori, trascino in giù o Indietro; pulsante "Apri Aspetto completo"; suggerimento una tantum; tocco singolo invariato verso Aspetto. Caselle, messaggi, codici e notifiche intatti.

## [1.1.2] - 2026-12-31

- Corretta la regressione SuiteMotion all'apertura: la prima schermata restava spostata a destra e tagliata fuori schermo perché la transizione partiva da progresso 1 e si assestava solo al cambio sezione. Ora nasce assestata (progresso iniziale 0, con test di regressione); animazioni al cambio sezione invariate. Nessuna funzione cambiata.


## [1.1.1] - 2026-12-31

- Nuova icona launcher della suite (artwork navy glossy approvato, busta con scudo e clessidra), adattiva a tutto campo con maschere tonda/squircle/quadrata verificate. Nessuna funzione cambiata.

## [1.1.0] - 2026-12-31

- Animazioni interfaccia SuiteMotion: taratura Fluido predefinita, preset Morbido/Vivace e interruttore in Aspetto, barra sezioni a pillola con badge non letti, pressione a molla, transizioni schermate, sfondo Cerchi in Canvas.
- Liste messaggi, contenuto email e codici mai animati; animazioni e sfondo in pausa durante rete/caricamento. Nessuna funzione cambiata.

## [1.0.1] - 2026-12-24

- Aggiornamenti OTA: sezione Aggiornamenti in Aspetto, controllo manuale via update.json, download con verifica SHA-256/package/firma e conferma Android (niente installazione silenziosa).


## [1.0.0] - 2026-12-21

- Prima pubblicazione pubblica del codice sorgente su GitHub.
- Repository pubblicato con licenza GPL-3.0.
- Le prossime versioni saranno aggiunte qui a ogni aggiornamento.
