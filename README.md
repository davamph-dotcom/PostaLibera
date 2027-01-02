# PostaLibera

Client Android leggero e aggregatore di caselle separate per proteggere la
privacy durante registrazioni a newsletter e servizi online. Fa parte della
suite di app di Davide (design comune, categorie, Aspetto con ingranaggio
flottante, "Le tue app", log tecnico copiabile).

## Provider modulari

L'interfaccia parla solo con l'interfaccia `MailProvider`
(`provider/MailProvider.kt`). La v1 implementa **Mail.tm**
(`provider/MailTmProvider.kt`, API pubbliche https://docs.mail.tm, sola
ricezione, domini condivisi). Un futuro provider con dominio personale
(es. Cloudflare Workers + Email Routing) si aggiunge implementando la
stessa interfaccia, senza rifare le schermate.

## Funzioni v1

- Sezioni Caselle / Messaggi / Codici / Impostazioni con menu "Cosa vuoi fare?" e stato sempre visibile in testa (+ Aspetto dall'ingranaggio, pressione lunga = pannello rapido).
- Generazione indirizzi via API Mail.tm, etichetta/note, copia negli
  appunti, archiviazione, eliminazione locale o dell'account remoto.
- Posta unificata o filtrata per indirizzo, ricerca, solo non letti.
- Lettura testo/HTML: HTML in WebView con JavaScript disattivato e
  caricamento remoto bloccato (niente pixel di tracciamento); i link si
  aprono nel browser solo su tocco esplicito.
- Allegati: elenco, salvataggio in Download, condivisione.
- Estrazione rapida di codici/stringhe brevi dal messaggio, copia a tocco.
- Credenziali cifrate sul dispositivo (AES-GCM, chiave in Android
  KeyStore); backup disattivato.
- Notifiche: controllo periodico WorkManager (minimo 15 minuti, non
  esatto, solo con rete), attivabile per singolo indirizzo.

## Limiti onesti

- Mail.tm: domini condivisi "usa e getta", alcuni servizi li bloccano;
  sola ricezione, niente invio; la disponibilita' dipende dal servizio.
- Le notifiche non sono istantanee: Android decide quando eseguire il
  controllo periodico (batteria, Doze, restrizioni del produttore).
- Non usare questi indirizzi per account importanti o recupero password
  critico: non controlli il dominio.

## Build

Stessa ricetta offline della suite (Gradle in-process, mirror locale in
`~/workspace/local-maven`, firma stabile in `una cartella privata fuori dal repository/` fuori
dal sorgente). Licenza GPL-3.0 (vedi LICENSE e NOTICE).

## Pubblicazione GitHub

- Versione corrente: **1.2.0**
- Storico delle versioni: [CHANGELOG.md](CHANGELOG.md)
- Licenza: [GPL-3.0](LICENSE). Chi riusa o modifica il codice deve mantenere il progetto open source secondo i termini della licenza.
- La chiave di firma e le sue password non sono incluse: per compilare una release occorre configurare una propria firma in `keystore.properties` (file escluso da Git).
- Alcuni asset binari non sono inclusi nello snapshot sorgente: vedi [ASSETS.md](ASSETS.md).
