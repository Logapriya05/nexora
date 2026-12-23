# Abt-Buy: names of the same products in two shops

Test data only; it is not part of the application.

- **Origin:** "Abt-Buy" of the [benchmark datasets for entity resolution](https://dbs.uni-leipzig.de/research/projects/benchmark-datasets-for-entity-resolution),
  database group of Prof. Erhard Rahm, Leipzig University. Paper: H. Köpcke, A. Thor, E. Rahm: Evaluation of entity resolution approaches on
  real-world match problems. VLDB 2010.
- **Licence:** "made available [...] under the Creative Commons license", with credit to that page and the paper. The page names no version.
- **Downloaded** on 2026-12-23 from the copy of the University of Mannheim,
  [CompERBench](https://data.dws.informatik.uni-mannheim.de/benchmarkmatchingtasks/), because the Leipzig server did not answer.
- **Changed:** descriptions and prices are left out, the files are UTF-8, and `pairs.csv` keeps only the pairs marked as the same product
  (1,093; the original lists 1,097).

| File | Content |
|---|---|
| `abt.csv` | 1,081 product names of abt.com |
| `buy.csv` | 1,092 product names of buy.com with the maker |
| `pairs.csv` | which of them are the same product |
