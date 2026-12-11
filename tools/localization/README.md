# Translations

SaveKey for Desktop is in the same nine languages as SaveKey for Android: English, German, Spanish,
French, Italian, Norwegian (Bokmål, Nynorsk) and Portuguese (Brazil, Portugal). It follows the
computer's language. The words are the iPhone app's, so all three apps say the same thing.

- `app/src/main/composeResources/values/strings.xml` has the English texts, by name. A text that is
  the same as in SaveKey for Android keeps Android's name.
- `from-android/` is copied unchanged from SaveKey for Android (`tools/core-sync/sync.sh`, from the
  commit in `tools/core-sync/UPSTREAM`): Android's English texts, its translations and Norwegian,
  and the iPhone app's tables, keyed by the iPhone's English.
- `desktop_strings.py` has the texts only the desktop app has (or words differently), by name;
  `desktop_nordic.py` has their Norwegian.
- `make_strings.py` writes `values-*/strings.xml` next to the English. For each text it takes
  `desktop_strings.py`, or else Android's translation of the same name and English, or else the
  iPhone translation of the same English.

After adding or changing an English text, add its translations to `desktop_strings.py` and
`desktop_nordic.py` (unless Android or the iPhone app already has that exact text), then run:

```sh
python3 tools/localization/make_strings.py
```

CI fails if a text has no translation, its placeholders differ, or the generated files are out of
date. Don't edit the `values-*` files by hand.
