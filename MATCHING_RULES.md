# Matching rules and tricky cases

This document explains **how the tool decides that two rows are the same person**, and walks through
the edge cases it was built to handle. For build/run instructions see [README.md](README.md).

The guiding principle: **a wrong merge is worse than a missed merge.** A missed duplicate costs a
human a minute; a wrong merge silently destroys a contact. So the tool merges only when the evidence
is strong, and lists everything doubtful for manual review.

---

## 1. Pipeline overview

```
CSV ──► ContactLoader ──► DuplicateMatcher ──► ContactMerger ──► self-check ──► output CSV
        (validate,         (blocking,           (survivor,          (no email/phone
         normalize)         union-find,          fill gaps,          may be lost)
                            review list)         keep extras)
```

---

## 2. Normalization (`ContactNormalizer`)

Matching never compares raw strings. Every field is first reduced to a canonical form.

### Email
- Trimmed and lowercased: `MARIA.GARCIA@GMAIL.COM ` → `maria.garcia@gmail.com`.
- Must look like `x@y.z`. An invalid email is **kept in the output exactly as written** but is
  **not used for matching** (a warning is printed).

### Phone
Reduced to a 9-digit Spanish national number:

1. Strip every non-digit character.
2. Drop a leading international `00`.
3. Drop the `34` country code if 11 digits remain.
4. Accept only if exactly 9 digits are left.

| Input | Normalized |
|---|---|
| `+34 600 11 22 33` | `600112233` |
| `600-112-233` | `600112233` |
| `0034600112233` | `600112233` |
| `+34600112233` | `600112233` |
| `+1 415 555 0100` | *(invalid – kept as-is, not used for matching)* |

Valid phones are written back in one consistent format: `+34 600 112 233`.

### Name
Names are turned into a list of tokens:

- Accents removed (`María` → `maria`), lowercased.
- Dots become spaces (`J. Ruiz` → `j ruiz`).
- `Last, First` is reordered so the first token is always the first name:
  `García López, María` → `[maria, garcia, lopez]`.

---

## 3. Name compatibility

Two names are **compatible** when:

1. **First names match**: equal, or one is a prefix of the other. This covers initials
   (`J` ~ `Javier`) and short forms (`Javi` ~ `Javier`).
2. **Surnames overlap**: at least one surname token of one name is compatible (equal/prefix) with
   one of the other. If either side has no surname at all, this condition is satisfied.

| Name A | Name B | Compatible? | Why |
|---|---|---|---|
| María García | Maria Garcia | ✅ | accents ignored |
| María García | García López, María | ✅ | `Last, First` reordered; `garcia` shared |
| Javier Ruiz | J. Ruiz | ✅ | initial `j` ~ `javier` |
| Javier Ruiz | Javi Ruiz Moreno | ✅ | `javi` prefix of `javier`; `ruiz` shared |
| Lucía Fernández | Lucía F. | ✅ | surname initial `f` ~ `fernandez` |
| Carlos Pérez | Elena Pérez | ❌ | different first names |
| Javier Ruiz | Juan Ruiz | ❌ | `javier` vs `juan` |
| Ana Torres | Ana López | ❌ | no surname overlap |

Name compatibility alone **never** triggers a merge – it is a guard on top of contact evidence.

---

## 4. Matching rule (`DuplicateMatcher`)

> Two contacts are the same person if they share a normalized **email OR phone**
> **AND** their names are compatible.

### Blocking
Contacts are bucketed by normalized email (`E:…`) and phone (`P:…`). Only contacts inside the same
bucket are compared, so the main pass is not O(n²).

### Evidence order
Buckets are processed in sorted order, and `E:` sorts before `P:`, so **email evidence is applied
before phone evidence**. Email is the stronger signal (phones are often shared by households or
offices), so it gets to shape the groups first. Processing order is deterministic, so the same input
always produces the same output.

### Grouping without chaining
Matches are combined with a union-find structure, but with an extra rule:

> Two groups are joined only if **every** name in one group is compatible with **every** name in
> the other.

Plain transitive closure would let a vague "bridge" row glue two different people together
(see case 5.3). The all-pairs check prevents that.

### Review list
Anything uncertain is **kept separate** and reported under *"Needs manual review"*:

- Shared email/phone but incompatible names.
- Shared email/phone, compatible pair, but merging would put incompatible names in one group.
- Compatible names with **no** shared email or phone (possible duplicate, not enough evidence).

---

## 5. Tricky cases handled

Examples below come from `data/contacts.csv` and the unit tests.

### 5.1 Same person, different formatting
```
1,María García,maria.garcia@gmail.com,+34 612 345 678,Madrid
6,Maria Garcia,MARIA.GARCIA@GMAIL.COM ,612345678,Madrid
13,"García López, María",mgarcia@acme.es,0034 612 34 56 78,Madrid
```
- 1 and 6: same email after trim/lowercase, names equal after removing accents.
- 13: different email, but same phone after normalization, and `Last, First` with a second surname
  is still compatible.
- Result: **one contact (id 1)**, `mgarcia@acme.es` kept in `other_emails`.

### 5.2 Three phone formats, one person
```
4,Lucía Fernández,lucia.fernandez@gmail.com,+34 600 11 22 33,Bilbao
11,Lucia Fernandez,,600-112-233,Bilbao
16,Lucía F.,lfernandez@uni.eus,0034600112233,Bilbao
```
All three phones normalize to `600112233`; `Lucía F.` is compatible through the surname initial.
Row 11 has no email – that's fine, the phone is enough. Result: **id 4**, with
`lfernandez@uni.eus` in `other_emails`.

### 5.3 Bridge row must not chain two people
```
1,Javier Ruiz,jruiz@empresa.com,,Madrid
2,J. Ruiz,jruiz@empresa.com,655 123 456,Madrid
3,Juan Ruiz,juan.ruiz@gmail.com,655123456,Madrid
```
`J. Ruiz` is compatible with both `Javier Ruiz` (shared email) and `Juan Ruiz` (shared phone).
Naive transitive merging would produce one "Javier/Juan Ruiz". Here:

1. Email is processed first → `Javier Ruiz` + `J. Ruiz` are grouped.
2. Phone links `J. Ruiz` to `Juan Ruiz`, but `Juan` is not compatible with `Javier` already in the
   group → **not merged**, reported as *"merging would join incompatible names"*.

In the sample file the same pattern resolves differently because the third row is
`Javi Ruiz Moreno`, which *is* compatible with everyone in the group – so ids 3, 8 and 14 merge.

### 5.4 Shared phone, different people (family / office landline)
```
5,Carlos Pérez,carlos.perez@hotmail.com,+34 91 555 12 34,Madrid
9,Elena Pérez,elena.perez@gmail.com,+34 91 555 12 34,Madrid
```
Same phone, same surname, same city – but different first names. A shared phone alone is never
enough. **Both kept**, pair flagged for review.

### 5.5 Same name, no shared contact data
```
1,María García,maria.garcia@gmail.com,+34 612 345 678,Madrid
10,María García,maria.garcia@outlook.es,+34 699 111 222,Sevilla
```
Identical names, but different email, phone and city. Common names are common – this could be two
people. **Kept separate**, listed as *"similar names but no shared email/phone"*. Same for
`Pedro Sánchez Ruiz` / `Pedro Sanchez` and `Ana Torres` / `Ana Torres Vidal`.

### 5.6 Invalid or missing data
- **Missing email or phone**: the row is still loaded; it can match on whichever field it has.
- **Invalid email/phone** (e.g. `not-an-email`, `+1 415 555 0100`): kept verbatim in the output,
  excluded from matching, warning printed. A foreign number must not be truncated into a false
  Spanish match.
- **No valid email and no valid phone**: kept, warning printed; it can never be auto-merged.

### 5.7 Structurally broken rows
These go to `*_rejected.csv` with line number, reason and the raw line – never silently dropped:

| Problem | Reason written |
|---|---|
| Wrong number of columns | `expected 5 columns, found N` |
| Unterminated quote | `unterminated quoted field` |
| Non-numeric id | `invalid id 'abc'` |
| Repeated id | `duplicate id N` |
| Empty name | `missing name (id N)` |

Blank lines are skipped. A wrong header or empty file aborts the run.

### 5.8 CSV quirks
- Quoted fields with commas: `"García López, María"` is one field.
- Escaped quotes: `"say ""hi"""` → `say "hi"`.
- UTF-8 BOM and header case (`﻿ID,Name,…`) are accepted.
- Output values containing commas or quotes are re-quoted correctly.

---

## 6. Merge rules (`ContactMerger`)

- **Survivor**: lowest id in the group keeps its id, name and primary email/phone.
- **Fill gaps**: if the survivor's email, phone or city is empty, it is taken from the next member.
- **Keep extras**: other distinct emails/phones go into `other_emails` / `other_phones`
  (`;`-separated). Values are deduplicated in normalized form, so `612345678` and
  `+34 612 345 678` don't appear twice.
- `other_phones` is only written when at least one contact needs it.

---

## 7. Safety net

After merging, `DeduplicationService.verifyNoDataLost` checks that **every email and phone of every
valid input row** appears in the output (main or `other_*` column). If anything is missing the run
fails instead of writing a lossy file.

---

## 8. Result on the sample

```
20 contacts -> 13 unique

Merged:
  id 1  <- 6, 13   [María García, Maria Garcia, García López, María]
  id 3  <- 8, 14   [Javier Ruiz, J. Ruiz, Javi Ruiz Moreno]
  id 4  <- 11, 16  [Lucía Fernández, Lucia Fernandez, Lucía F.]
  id 12 <- 20      [Sergio Molina, Sergio Molina]

Needs manual review (not merged):
  5 & 9    shared phone, different first names
  1 & 10   same name, no shared email/phone (Madrid / Sevilla)
  2 & 17   Pedro Sánchez Ruiz / Pedro Sanchez, no shared email/phone
  6 & 10   same as 1 & 10 (6 was merged into 1)
  7 & 18   Ana Torres / Ana Torres Vidal, no shared email/phone
  10 & 13  same as 1 & 10 (13 was merged into 1)
```

---

## 9. Known weaknesses of the rules

- **Prefix matching is permissive**: `Ana` ~ `Anabel`, `Mar` ~ `María`. A nickname dictionary or
  Jaro-Winkler with a threshold would be stricter.
- **Missing surname is treated as compatible**: a row named just `María` matches any María sharing
  an email/phone.
- **Order dependence in bridge cases**: when a bridge row is compatible with two incompatible people,
  the first evidence processed wins. These cases are always reported for review.
- **Spain-only phone parsing**: use `libphonenumber` for international data.
- **Review pass is O(n²)**: block by normalized surname for large files.
- **Review list can repeat a pair** through merged members (e.g. `1 & 10` and `6 & 10`).
