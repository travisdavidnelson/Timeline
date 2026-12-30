# Timeline
Transforms a json source file of historical data into a SVG image embedded within an HTML page.

To run from Timeline project top-level folder:
  ./bin/timeline.sh path/to/projectRoot/ [project1...projectN]
  ./bin/timeline.sh --check path/to/projectRoot/ [project1...projectN]

ex: sh ./bin/timeline.sh src/main/resources/ WorldHistory

For data file DataFileX.json in projectRoot/ProjectY find output at projectRoot/ProjectY/output/DataFileX.html and -.svg
