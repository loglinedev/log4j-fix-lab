#!/bin/bash
set -uo pipefail
cd "$(dirname "$0")"
SCENARIOS="unit provider" ./run.sh 2.25.6 > /dev/null
./run.sh 2.26.1 > /dev/null
./run.sh head target/base-jars-2x-4a6005db8f 2x-base-4a6005db8f > /dev/null
./run.sh head target/head-jars-99fe09d335 pr-4509-head-99fe09d335 > /dev/null
for v in del-branch1 del-branch2 del-branch3 suggestion; do
  SCENARIOS="unit provider async-props" ./run.sh head target/variant-$v variant-$v > /dev/null
done
ls ../output
