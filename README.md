# Timeline
Transforms a json source file of historical data into a SVG image embedded within an HTML page.

To run from Timeline project top-level folder:
  ./bin/timeline.sh path/to/projectRoot/ [project1...projectN]
  ./bin/timeline.sh --check path/to/projectRoot/ [project1...projectN]

ex: sh ./bin/timeline.sh src/main/resources/ WorldHistory

For data file DataFileX.json in projectRoot/ProjectY find output at projectRoot/ProjectY/output/DataFileX.html and -.svg

## Approximate dates

`startApproximate` and `endApproximate` apply to the `timespan` of people, titles and background
events, in both the legacy and the recursive JSON formats. The fade extends outward from the
stated date: before the start, or after the end.

- Absent or `false`: the date is exact.
- `true`: use the timeline's `config.approximateDuration`, or the legacy 10% fade if that setting is absent.
- A duration string: a positive whole number followed by `y` (years), `m` (months), `w` (weeks) or `d` (days), such as `"25y"`, `"6m"`, `"2w"` or `"10d"`.
- A date string: the outer date where the fade ends. It uses the same formats as `start` and `end`: a year (`"440 BC"`, `"1917"`), a month and year (`"5/1917"`), or a month, day and year (`"5/17/1917"`), with optional upper-case `BC`.

A bare number is a year; durations always have a unit suffix. `"1917"` therefore means the year 1917,
while `"1917y"` means a duration of 1917 years. Durations and dates must be written as quoted JSON strings.

The following two timespans draw the same fade:

```json
{"start": "430 BC", "end": "420 BC", "startApproximate": "440 BC", "endApproximate": "415 BC"}
{"start": "430 BC", "end": "420 BC", "startApproximate": "10y", "endApproximate": "5y"}
```

When the outer date and the stated date fall on the same month and day, the difference is converted
to years using the same average year as duration strings (365.25 days). There is no year 0 between
1 BC and AD 1. All other date differences use the exact number of calendar days.

A `startApproximate` date must be strictly earlier than `start`, and an `endApproximate` date must be
strictly later than `end`. The end may also be derived from `start` and `duration`. A duration
approximation does not require the corresponding date, but a date approximation needs that date to
measure from. Invalid approximations are errors reported during generation and by `--check`.
The configuration setting `approximateDuration` accepts only durations.
