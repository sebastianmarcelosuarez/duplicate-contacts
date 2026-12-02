# Duplicate contacts

Cleans a hand-maintained address book (`id,name,email,phone,city`): validates the file,
finds rows that are the same person, merges them and writes a deduplicated CSV.

## Run

```bash
mvn package                                   # builds and runs the tests
java -jar target/duplicate-contacts-1.0.0.jar data/contacts.csv [output.csv]
```

### Choosing the input file

Tell the tool where your file is in any of these ways:

```bash
# 1. Positional: input, then optional output
java -jar target/duplicate-contacts-1.0.0.jar ~/Downloads/contacts.csv

# 2. Named options (any order; --input=FILE also works)
java -jar target/duplicate-contacts-1.0.0.jar --input ~/Downloads/contacts.csv --output ~/Desktop/clean.csv
java -jar target/duplicate-contacts-1.0.0.jar -i ~/Downloads/contacts.csv -o ~/Desktop/clean.csv

# 3. No arguments: the tool asks for the path
java -jar target/duplicate-contacts-1.0.0.jar
Path to the contacts CSV file: ~/Downloads/contacts.csv

# Help
java -jar target/duplicate-contacts-1.0.0.jar --help
```

- Relative paths are resolved from the current directory; `~` expands to your home folder and
  surrounding quotes are ignored (handy when pasting paths with spaces).
- If `--output` is omitted, the result is written next to the input as `<input>_deduplicated.csv`.
- A missing file, unreadable file, missing output folder or wrong header produces a clear error
  message and a non-zero exit code (`1` = file problem, `2` = wrong usage).
- **In IntelliJ**: *Run → Edit Configurations → Program arguments*, e.g.
  `--input /path/to/contacts.csv`, or leave it empty and type the path in the Run console.

Outputs:
- `contacts_deduplicated.csv` – one row per person (`other_emails` / `other_phones` keep extra values;
  `other_phones` is only written when some contact has one)
- `contacts_deduplicated_rejected.csv` – rows that could not be loaded, with line number and reason
- console report – warnings, merges performed, and pairs that **need manual review**

## How duplicates are decided

1. **Normalize**: email trimmed + lowercased; phone reduced to 9 digits (`+34 600 11 22 33`,
   `600-112-233`, `0034600112233` are the same); names without accents/dots, `Last, First` reordered.
2. **Match**: same email **or** phone **and** compatible names (first name equal, prefix or initial;
   at least one surname overlapping). A shared phone alone is not enough (e.g. a family landline).
3. **No chaining**: groups are only joined if every name in one is compatible with every name in the other.
   Email evidence is applied before phone evidence.
4. **Merge**: lowest id survives, empty fields are filled from the others, extra contact data is kept.
5. **Safety net**: the run fails if any input email/phone would be missing from the output.

Uncertain cases (similar names without shared contact data, shared phone with different names)
are never merged automatically – they are listed for a human decision.

See [MATCHING_RULES.md](MATCHING_RULES.md) for the full rules and a walkthrough of the tricky cases.

## Test data

| File | Purpose |
|---|---|
| `data/contacts.csv` | The provided sample (20 rows → 13 unique) |
| `data/contacts_messy.csv` | Corner cases (38 rows → 31 valid, 7 rejected → 22 unique) |

```bash
java -jar target/duplicate-contacts-1.0.0.jar data/contacts_messy.csv
```

The messy file is grouped by id range, one corner case per block. The same file is in
`src/test/resources` and checked by `MessyDataTest`.

| Ids | Corner case | Expected |
|---|---|---|
| header | UTF-8 BOM, `ID , Name,EMAIL,…`, mixed CRLF/LF line endings | accepted |
| 101–103 | Padded name, `Martín, María José`, ALL CAPS, `+34 (610) 10.10.10` / `0034-610-…`, email case + spaces | merged into 101 |
| 110–111 | `Íñigo Muñoz` vs `Inigo Munoz`; survivor missing phone and city | merged, gaps filled |
| 120–122 | Bridge row `J. Ruiz` shares email with Javier and phone with Juan | Javier + J. merged, Juan kept, review |
| 130–132 | Chain email → phone, all names compatible (`S. Navarro`) | merged into 130 |
| 140–142 | Office switchboard shared by 3 people, 3 phone formats | kept, 3 review pairs |
| 150–151 | Family email shared by Pedro and Marta López | kept, review |
| 160–161 | Same name, nothing shared | kept, review |
| 170–171 | `Ana` / `Anabel` + shared phone | **merged** (known weakness) |
| 180–181 | `Lucía` with no surname + shared phone | **merged** (known weakness) |
| 190–191 | `"José ""Pepe"" Gil"`, quoted city with comma | merged, quoting preserved |
| 200–204 | Invalid emails (`x@`, `a@@b.com`, `x@empresa`), phones `n/a`, `12345`, `+1 …`, both empty | kept verbatim, never matched |
| 205 | `+44 610 101 010 99` (would collide with 101 if truncated) | kept separate |
| 215 | Id with spaces ` 215 ` | accepted |
| rejected | Duplicate id, `abc` id, empty / blank name, 3 and 7 columns, unterminated quote; blank lines skipped | 7 rows in `_rejected.csv` |

## Structure

| Class | Responsibility |
|---|---|
| `CsvSupport` | CSV parsing/writing (quotes, escaped quotes, BOM) |
| `ContactLoader` | Header check, validation, rejected rows, warnings |
| `ContactNormalizer` | Email/phone/name normalization, name compatibility |
| `DuplicateMatcher` | Blocking by email/phone, union-find grouping, review list |
| `ContactMerger` | Survivor selection and output rows |
| `DeduplicationService` | Orchestration (no I/O) + data-loss self-check |
| `DeduplicateContactsApp` | CLI: file I/O and report |

## Known limitations / next steps

- Phones are assumed Spanish; use `libphonenumber` for international numbers.
- CSV is parsed line by line (no multi-line quoted fields); use Apache Commons CSV in production.
- Name matching is prefix-based (`Ana` ~ `Anabel`); a nickname dictionary or Jaro-Winkler would be stricter.
- Merge result can depend on evidence order in rare bridge cases; those are reported for review.
- The "similar names" review is O(n²); block by normalized surname for large files.
- Survivor rule is "lowest id"; with timestamps, "most recent / most complete" would be better.
