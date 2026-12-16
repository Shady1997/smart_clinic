// Run by the mongo-init Job as root, connected directly to mongo-0. Safe to run any number of times.
const members = parseInt(process.env.MEMBERS || "1", 10);
const host = (i) => `mongo-${i}.mongo.smart-clinic-data.svc.cluster.local:27017`;

// 1. Replica set: start it once, later only add members that are missing (e.g. going from 1 to 3).
let initiated = true;
try {
  rs.status();
} catch (e) {
  if (e.codeName === "NotYetInitialized" || /no replset config/i.test(String(e.message))) initiated = false;
  else throw e;
}
if (!initiated) {
  print(`Starting replica set rs0 with ${members} member(s)`);
  rs.initiate({
    _id: "rs0",
    // mongo-0 is preferred as primary so this script (connected to it) can finish the setup.
    members: Array.from({ length: members }, (_, i) => ({ _id: i, host: host(i), priority: i === 0 ? 2 : 1 })),
  });
}

for (let t = 0; t < 120 && !db.hello().isWritablePrimary; t++) sleep(1000);
if (!db.hello().isWritablePrimary) {
  // Another member is primary right now (after a failover). Nothing is wrong; the user already exists.
  print("mongo-0 is not the primary at the moment; skipping member and user changes.");
  quit(0);
}

const have = rs.conf().members.map((m) => m.host);
for (let i = 0; i < members; i++) {
  if (!have.includes(host(i))) {
    print(`Adding member ${host(i)}`);
    rs.add({ host: host(i) });
  }
}

// 2. The API's own user: read and write its database, nothing else.
const appDb = db.getSiblingDB(process.env.APP_DB);
const user = process.env.APP_USER;
const roles = [{ role: "readWrite", db: process.env.APP_DB }];
if (appDb.getUser(user)) {
  appDb.updateUser(user, { pwd: process.env.APP_PASSWORD, roles });
  print(`Updated user ${user}`);
} else {
  appDb.createUser({ user, pwd: process.env.APP_PASSWORD, roles });
  print(`Created user ${user}`);
}
