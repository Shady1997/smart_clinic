#!/bin/sh
# Initiates a single-node replica set (needed for MongoDB transactions) if not already initiated.
mongosh --quiet --host mongo:27017 --eval '
try { rs.status().ok } catch (e) {
  rs.initiate({ _id: "rs0", members: [{ _id: 0, host: "mongo:27017" }] }).ok
}'
