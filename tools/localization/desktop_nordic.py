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
N("auto_type_not_allowed_mac",
  "Autoskriving trenger tillatelsen din til at SaveKey kan styre appen du fyller ut i. Klikk på «Åpne Personvern og sikkerhet», gi SaveKey tilgang der, og start SaveKey på nytt.",
  "Autoskriving treng løyvet ditt til at SaveKey kan styre appen du fyller ut i. Klikk på «Opne Personvern og tryggleik», gi SaveKey tilgang der, og start SaveKey på nytt.")
N("auto_type_not_allowed_mac_app",
  "SaveKey har ikke lov til å styre %1$s. Klikk på «Åpne Personvern og sikkerhet», la SaveKey styre %1$s, og start SaveKey på nytt.",
  "SaveKey har ikkje lov til å styre %1$s. Klikk på «Opne Personvern og tryggleik», la SaveKey styre %1$s, og start SaveKey på nytt.")
N("auto_type_stopped_mac",
  "Autoskrivingen stoppet: Appen du fyller ut i, må være i forgrunnen mens SaveKey skriver. Hvis macOS spurte om SaveKey kan styre den, tillat det og prøv igjen.",
  "Autoskrivinga stoppa: Appen du fyller ut i, må vere i framgrunnen medan SaveKey skriv. Om macOS spurde om SaveKey kan styre den, tillat det og prøv igjen.")
N("open_privacy_settings", "Åpne Personvern og sikkerhet", "Opne Personvern og tryggleik")
N("auto_type_unavailable", "Autoskriving er ikke tilgjengelig på dette skrivebordet.", "Autoskriving er ikkje tilgjengeleg på dette skrivebordet.")
N("fill", "Fyll ut", "Fyll ut")
N("fill_username", "Fyll ut brukernavn", "Fyll ut brukarnamn")
N("fill_password", "Fyll ut passord", "Fyll ut passord")
N("more_fill",
  "Mer utfylling",
  "Meir utfylling")
N("fill_password_next",
  "Vent på passordsiden, og trykk så «Fyll ut passord».",
  "Vent på passordsida, og trykk så «Fyll ut passord».")
N("start_again",
  "Start på nytt",
  "Start på nytt")
N("two_pages_title",
  "Fylle ut denne oppføringen i to trinn?",
  "Fylle ut denne oppføringa i to steg?")
N("two_pages_text",
  "Spør dette nettstedet om passordet på en side nummer to? Fra nå av skriver «Fyll ut» brukernavnet først og passordet ved neste trykk. Du kan endre dette i oppføringens Autoskriving-del.",
  "Spør denne nettstaden om passordet på ei side nummer to? Frå no av skriv «Fyll ut» brukarnamnet først og passordet ved neste trykk. Du kan endre dette i Autoskriving-delen til oppføringa.")
N("two_pages_yes",
  "Fyll ut i to trinn",
  "Fyll ut i to steg")
N("not_now",
  "Ikke nå",
  "Ikkje no")
N("auto_type_one_page",
  "Brukernavn og passord på én side",
  "Brukarnamn og passord på éi side")
N("auto_type_two_pages",
  "Brukernavn og passord på to sider",
  "Brukarnamn og passord på to sider")
N("auto_type_own",
  "Egen sekvens",
  "Eigen sekvens")
N("auto_type_sequence",
  "Sekvens",
  "Sekvens")
N("auto_type_one_page_footer",
  "«Fyll ut» skriver brukernavnet, Tab, passordet og Enter (eller gruppens egen sekvens).",
  "«Fyll ut» skriv brukarnamnet, Tab, passordet og Enter (eller den eigne sekvensen til gruppa).")
N("auto_type_two_pages_footer",
  "«Fyll ut» skriver brukernavnet og Enter. Deretter, på passordsiden, skriver «Fyll ut passord» passordet og Enter.",
  "«Fyll ut» skriv brukarnamnet og Enter. Deretter, på passordsida, skriv «Fyll ut passord» passordet og Enter.")
N("auto_type_own_footer",
  "En KeePass-sekvens, for eksempel {USERNAME}{TAB}{PASSWORD}{ENTER}. {DELAY 3000} venter tre sekunder; bruker siden lengre tid, havner resten i feil felt.",
  "Ein KeePass-sekvens, til dømes {USERNAME}{TAB}{PASSWORD}{ENTER}. {DELAY 3000} ventar tre sekund; brukar sida lengre tid, hamnar resten i feil felt.")
N("enter_after_fill_one", "Trykk Enter etter «Fyll ut brukernavn» eller «Fyll ut passord»",
  "Trykk Enter etter «Fyll ut brukarnamn» eller «Fyll ut passord»")
N("enter_after_fill_one_footer", "For innlogginger over to sider, som Googles: Enter sender hver side av seg selv.",
  "For innloggingar over to sider, som Google sine: Enter sender kvar side av seg sjølv.")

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
  "Leser en eksport fra Bitwarden (JSON eller CSV), Apple Passord eller Safari (CSV eller ZIP), Chrome, Edge, Brave, Firefox, 1Password, LastPass eller Proton Pass inn i en ny gruppe. Mappene blir grupper inni den.",
  "Les ein eksport frå Bitwarden (JSON eller CSV), Apple Passord eller Safari (CSV eller ZIP), Chrome, Edge, Brave, Firefox, 1Password, LastPass eller Proton Pass inn i ei ny gruppe. Mappene blir grupper inni henne.")
N("import_passkeys",
  "Passnøkler som ikke ble importert: %1$d. SaveKey kan ikke bruke dem, så ikke slett dem fra %2$s.",
  "Passnøklar som ikkje vart importerte: %1$d. SaveKey kan ikkje bruke dei, så ikkje slett dei frå %2$s.")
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

N("quick_unlock_reason", "Låse opp en SaveKey-database", "Låse opp ein SaveKey-database")
N("quick_unlock_footer_windows",
  "SaveKey oppbevarer hovednøkkelen til denne databasen kryptert for Windows-kontoen din og ber om Windows Hello (ansikt, fingeravtrykk eller PIN) hver gang før den brukes. Passordet ditt lagres aldri. Mens du er pålogget, kan andre programmer du kjører, dekryptere den.",
  "SaveKey tek vare på hovudnøkkelen til denne databasen kryptert for Windows-kontoen din og ber om Windows Hello (andlet, fingeravtrykk eller PIN) kvar gong før han blir brukt. Passordet ditt blir aldri lagra. Medan du er pålogga, kan andre program du køyrer, dekryptere han.")
N("quick_unlock_footer_mac",
  "SaveKey oppbevarer hovednøkkelen til denne databasen i påloggingsnøkkelringen din og ber om Touch ID, eller passordet til Macen din, hver gang før den brukes. Passordet ditt lagres aldri. Mens du er pålogget, kan andre programmer du kjører, lese den fra nøkkelringen.",
  "SaveKey tek vare på hovudnøkkelen til denne databasen i påloggingsnøkkelringen din og ber om Touch ID, eller passordet til Macen din, kvar gong før han blir brukt. Passordet ditt blir aldri lagra. Medan du er pålogga, kan andre program du køyrer, lese han frå nøkkelringen.")

N("import_into_new",
  "%1$d oppføringer fra %2$s kommer i denne nye databasen, med mappene som grupper.",
  "%1$d oppføringar frå %2$s kjem i denne nye databasen, med mappene som grupper.")
