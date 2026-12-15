# SPDX-License-Identifier: AGPL-3.0-or-later
# Norwegian of the texts in desktop_strings.py (and of any other desktop text that Android's
# android_nordic.py doesn't have), by resource name. N(name, nb=Bokmål, nn=Nynorsk).
# Terms as on Android: hovednøkkel / hovudnøkkel, oppføring, gruppe, papirkurv / papirkorg,
# utklippstavle.

N("databases_footer",
  "Databasene blir liggende der de er (på denne datamaskinen, i en InLines-, Syncthing- eller skylagringsmappe …). SaveKey åpner og lagrer dem der.",
  "Databasane blir liggjande der dei er (på denne datamaskina, i ei InLines-, Syncthing- eller skylagringsmappe …). SaveKey opnar og lagrar dei der.")
N("wrong_password_or_key_file", "Feil passord eller nøkkelfil.", "Feil passord eller nøkkelfil.")
N("protected_value", "Beskyttet", "Verna")
N("not_protected_value", "Ikke beskyttet", "Ikkje verna")
N("opened_read_only", "Åpnet skrivebeskyttet. Endringer kan ikke lagres.", "Opna skriveverna. Endringar kan ikkje lagrast.")
N("lock_in_background_footer",
  "SaveKey er i bakgrunnen når ingen av vinduene er det aktive.",
  "SaveKey er i bakgrunnen når ingen av vindauga er det aktive.")
N("same_as_computer", "Samme som datamaskinen", "Same som datamaskina")
N("language_footer_desktop", "Endrer bare språket i SaveKey.", "Endrar berre språket i SaveKey.")
N("no_app_opens_desktop",
  "Ingen app på denne datamaskinen åpner %1$s. Bruk Lagre i … i stedet.",
  "Ingen app på denne datamaskina opnar %1$s. Bruk Lagre i … i staden.")
N("add_icon_from_picture", "Legg til eget ikon fra et bilde", "Legg til eige ikon frå eit bilete")
N("card_click_to_reveal", "Klikk på kortet for å vise eller skjule nummeret.", "Klikk på kortet for å vise eller skjule nummeret.")

# Website icons (Android has none, so no Norwegian from there).
N("website_icons", "Nettstedsikoner", "Nettstadikon")
N("show_website_icons", "Vis nettstedsikoner", "Vis nettstadikon")
N("delete_downloaded_icons", "Slett nedlastede ikoner", "Slett nedlasta ikon")
N("website_icons_footer",
  "Oppføringer med en nettadresse viser nettstedets logo – for eksempel Netflix-logoen på en Netflix-oppføring – i stedet for standardikonet. For å hente en logo kobler SaveKey seg til nettstedet, som kan se IP-adressen din, men ingenting fra databasen din. Logoer lagres bare på denne datamaskinen. Oppføringer med eget ikon beholder det.",
  "Oppføringar med ei nettadresse viser logoen til nettstaden – til dømes Netflix-logoen på ei Netflix-oppføring – i staden for standardikonet. For å hente ein logo koplar SaveKey seg til nettstaden, som kan sjå IP-adressa di, men ingenting frå databasen din. Logoar blir berre lagra på denne datamaskina. Oppføringar med eige ikon held på det.")

# Quick unlock.
N("quick_unlock", "Rask opplåsing", "Rask opplåsing")
N("quick_unlock_footer",
  "SaveKey oppbevarer hovednøkkelen til denne databasen i nøkkelringen din (GNOME Keyring eller KWallet) og ber om systempassordet ditt, eller fingeravtrykket, hver gang før den brukes. Passordet ditt lagres aldri. Så lenge du er logget inn, kan andre programmer du kjører, lese nøkkelringen din.",
  "SaveKey tek vare på hovudnøkkelen til denne databasen i nøkkelringen din (GNOME Keyring eller KWallet) og ber om systempassordet ditt, eller fingeravtrykket, kvar gong før han blir brukt. Passordet ditt blir aldri lagra. Så lenge du er logga inn, kan andre program du køyrer, lese nøkkelringen din.")
N("quick_unlock_setup",
  "Rask opplåsing trenger SaveKeys systemforespørsel, som krever administratorrettigheter for å installeres. Kjør dette én gang i en terminal:",
  "Rask opplåsing treng systemførespurnaden til SaveKey, som krev administratorrettar for å bli installert. Køyr dette éin gong i ein terminal:")
N("quick_unlock_master_key_changed",
  "Hovednøkkelen er endret. Lås opp med passordet ditt for å slå på rask opplåsing igjen.",
  "Hovudnøkkelen er endra. Lås opp med passordet ditt for å slå på rask opplåsing igjen.")
N("quick_unlock_missing",
  "Rask opplåsing må settes opp på nytt. Lås opp med hovedpassordet ditt.",
  "Rask opplåsing må setjast opp på nytt. Lås opp med hovudpassordet ditt.")
N("quick_unlock_not_confirmed",
  "Systemet bekreftet ikke at det er deg. Lås opp med hovedpassordet ditt.",
  "Systemet stadfesta ikkje at det er deg. Lås opp med hovudpassordet ditt.")
N("authentication_cancelled", "Autentiseringen ble avbrutt.", "Autentiseringa vart avbroten.")
N("prompt_quick_unlock_automatically", "Be om rask opplåsing automatisk", "Be om rask opplåsing automatisk")

# Auto-type.
N("auto_type", "Autoskriving", "Autoskriving")
N("auto_type_not_allowed",
  "Autoskriving trenger tillatelse fra skrivebordet til å bruke tastaturet, og den ble ikke gitt. Prøv igjen for å bli spurt på nytt.",
  "Autoskriving treng løyve frå skrivebordet til å bruke tastaturet, og det vart ikkje gitt. Prøv igjen for å bli spurd på nytt.")
N("auto_type_unavailable", "Autoskriving er ikke tilgjengelig på dette skrivebordet.", "Autoskriving er ikkje tilgjengeleg på dette skrivebordet.")
N("fill", "Fyll ut", "Fyll ut")

# Settings › Colours, and the top group's label.
N("colours", "Farger", "Fargar")
N("colour_blue", "Blå", "Blå")
N("colour_orange", "Oransje", "Oransje")
N("database_top_group", "Database", "Database")

# Import and export.
N("import_and_export", "Import og eksport", "Import og eksport")
N("import_from_other", "Importer fra en annen passordbehandler …", "Importer frå ein annan passordhandsamar …")
N("export_ellipsis", "Eksporter …", "Eksporter …")
N("import_footer",
  "Leser en eksport fra Bitwarden (JSON eller CSV), Apple Passord, Chrome, Edge, Brave, Firefox, 1Password, LastPass eller Proton Pass inn i en ny gruppe. Mappene blir grupper inni den.",
  "Les ein eksport frå Bitwarden (JSON eller CSV), Apple Passord, Chrome, Edge, Brave, Firefox, 1Password, LastPass eller Proton Pass inn i ei ny gruppe. Mappene blir grupper inni henne.")
N("import_found", "%1$d oppføringer fra %2$s. De legges i en ny gruppe, «%3$s».", "%1$d oppføringar frå %2$s. Dei blir lagde i ei ny gruppe, «%3$s».")
N("import_delete_file", "Eksportfilen er ikke kryptert: slett den når du er ferdig.", "Eksportfila er ikkje kryptert: slett ho når du er ferdig.")
N("import_action", "Importer", "Importer")
N("imported_from", "Importert fra %1$s", "Importert frå %1$s")
N("import_done", "%1$d oppføringer importert til «%2$s».", "%1$d oppføringar importerte til «%2$s».")
N("import_unknown",
  "SaveKey kjenner ikke igjen denne filen. Eksporter som CSV eller som ukryptert JSON i den andre passordbehandleren.",
  "SaveKey kjenner ikkje att denne fila. Eksporter som CSV eller som ukryptert JSON i den andre passordhandsamaren.")
N("import_encrypted",
  "Denne eksporten er kryptert. Eksporter på nytt uten kryptering, importer den filen og slett den etterpå.",
  "Denne eksporten er kryptert. Eksporter på nytt utan kryptering, importer den fila og slett ho etterpå.")
N("import_empty", "Denne filen har ingen oppføringer.", "Denne fila har ingen oppføringar.")
N("export_warning",
  "En eksport er ikke kryptert: alle som får filen, kan lese hvert passord i den. Behold den bare så lenge du trenger den, og slett den så.",
  "Ein eksport er ikkje kryptert: alle som får fila, kan lese kvart passord i henne. Ta vare på henne berre så lenge du treng henne, og slett henne så.")
N("export_as_bitwarden", "Bitwarden (JSON)", "Bitwarden (JSON)")
N("export_bitwarden_footer",
  "Grupper blir mapper; notater, egne felt, engangskoder og kort beholdes. Vedlegg og historikk eksporteres ikke.",
  "Grupper blir mapper; notat, eigne felt, eingongskodar og kort blir tekne vare på. Vedlegg og historikk blir ikkje eksporterte.")
N("export_as_csv", "CSV", "CSV")
N("export_csv_footer",
  "For Apple Passord, Chrome, Edge, Firefox og de fleste andre: bare pålogginger (tittel, nettadresse, brukernavn, passord, notater, engangskode).",
  "For Apple Passord, Chrome, Edge, Firefox og dei fleste andre: berre innloggingar (tittel, nettadresse, brukarnamn, passord, notat, eingongskode).")
N("exported", "%1$d oppføringer eksportert til «%2$s».", "%1$d oppføringar eksporterte til «%2$s».")
N("export_failed", "Filen kunne ikke skrives.", "Fila kunne ikkje skrivast.")

# Browser integration (KeePassXC-Browser).
N("browser_integration", "Nettleserintegrasjon", "Nettlesarintegrasjon")
N("fill_in_browsers", "Fyll ut passord i nettlesere", "Fyll ut passord i nettlesarar")
N("browser_set_up_in", "Satt opp i", "Sett opp i")
N("no_browser_found", "Fant ingen nettleser", "Fann ingen nettlesar")
N("get_browser_extension", "Hent utvidelsen KeePassXC-Browser", "Hent utvidinga KeePassXC-Browser")
N("browser_integration_footer",
  "Fyller ut passord i Firefox, Chrome, Edge, Brave og andre nettlesere med utvidelsen KeePassXC-Browser mens SaveKey er åpen. Hver nettleser spør her én gang før den kan bruke en database.",
  "Fyller ut passord i Firefox, Chrome, Edge, Brave og andre nettlesarar med utvidinga KeePassXC-Browser medan SaveKey er open. Kvar nettlesar spør her éin gong før han kan bruke ein database.")
N("browser_not_packaged", "Nettleserintegrasjon virker bare i installert SaveKey.", "Nettlesarintegrasjon verkar berre i installert SaveKey.")
N("browser_other_instance", "Et annet SaveKey-vindu er allerede koblet til nettleserne.", "Eit anna SaveKey-vindauge er alt kopla til nettlesarane.")
N("browser_keepassxc_kept_aside",
  "KeePassXCs egen nettlesertilkobling er satt på pause mens dette er på, og kommer tilbake når du slår det av.",
  "KeePassXC si eiga nettlesartilkopling er sett på pause medan dette er på, og kjem tilbake når du slår det av.")
N("connect_browser_title", "Koble til en nettleser?", "Kople til ein nettlesar?")
N("connect_browser_message",
  "En nettleser ber om å fylle ut passord fra «%1$s». Gi denne tilkoblingen et navn for å tillate det.",
  "Ein nettlesar ber om å fylle ut passord frå «%1$s». Gi denne tilkoplinga eit namn for å tillate det.")
N("connection_name", "Navn på tilkoblingen", "Namn på tilkoplinga")
N("connection_name_taken", "En annen nettleser bruker allerede dette navnet.", "Ein annan nettlesar brukar alt dette namnet.")
N("connect", "Koble til", "Kople til")
N("browser_connections", "Nettlesertilkoblinger", "Nettlesartilkoplingar")
N("browser_connections_footer",
  "Nettlesere som kan fylle ut passord fra denne databasen. En fjernet nettleser må spørre på nytt.",
  "Nettlesarar som kan fylle ut passord frå denne databasen. Ein fjerna nettlesar må spørje på nytt.")

N("quick_unlock_reason", "Låse opp en SaveKey-database", "Låse opp ein SaveKey-database")
N("quick_unlock_footer_windows",
  "SaveKey oppbevarer hovednøkkelen til denne databasen kryptert for Windows-kontoen din og ber om Windows Hello (ansikt, fingeravtrykk eller PIN) hver gang før den brukes. Passordet ditt lagres aldri. Mens du er pålogget, kan andre programmer du kjører, dekryptere den.",
  "SaveKey tek vare på hovudnøkkelen til denne databasen kryptert for Windows-kontoen din og ber om Windows Hello (andlet, fingeravtrykk eller PIN) kvar gong før han blir brukt. Passordet ditt blir aldri lagra. Medan du er pålogga, kan andre program du køyrer, dekryptere han.")
N("quick_unlock_footer_mac",
  "SaveKey oppbevarer hovednøkkelen til denne databasen i påloggingsnøkkelringen din og ber om Touch ID, eller passordet til Macen din, hver gang før den brukes. Passordet ditt lagres aldri. Mens du er pålogget, kan andre programmer du kjører, lese den fra nøkkelringen.",
  "SaveKey tek vare på hovudnøkkelen til denne databasen i påloggingsnøkkelringen din og ber om Touch ID, eller passordet til Macen din, kvar gong før han blir brukt. Passordet ditt blir aldri lagra. Medan du er pålogga, kan andre program du køyrer, lese han frå nøkkelringen.")
N("auto_type_not_allowed_mac",
  "Autoskriving trenger tillatelse til å styre Macen din. Slå på SaveKey i Systeminnstillinger › Personvern og sikkerhet › Tilgjengelighet, og prøv igjen.",
  "Autoskriving treng løyve til å styre Macen din. Slå på SaveKey i Systeminnstillingar › Personvern og tryggleik › Tilgjenge, og prøv igjen.")
