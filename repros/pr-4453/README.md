# PR #4453 — apache/logging-site#48 Fix the license name and the logo in the page footer (main)

workout: not applicable: site and Javadoc footer wording only (`antora-playbook.yaml`, root `pom.xml` `<bottom>`); no main or test code.

- State: MERGED, base `main`, head `37bd156c13`
- Merge commit: `2bb673f650f72e7043244f313e1abf8815748e08` (2026-11-04)
- Twin on `2.x`: #4452, merge commit `eaa9a12ab7`
- Review file: the maintainer's private review notes
- PR: https://github.com/apache/logging-log4j2/pull/4453

Kind confirmed on 2026-12-04 from the diff at the head. No repro project and no `output/`: there is no runtime behaviour to run. The footer text was checked by parsing the playbook, by the effective pom and on the live site; see the review file.
