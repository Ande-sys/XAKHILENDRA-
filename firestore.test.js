const { describe, it, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');

const PROJECT_ID = 'gen-lang-client-0555529168';
const DATABASE_ID = 'ai-studio-android-xakhilen-04b02d8f-482c-43f6-9bf5-17f64ccb5ec0';

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: '127.0.0.1',
      port: 8085,
      rules: fs.readFileSync('firestore.rules', 'utf8'),
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

after(async () => {
  await testEnv.cleanup();
});

const dbFor = (uid) =>
  uid
    ? testEnv.authenticatedContext(uid).firestore(DATABASE_ID)
    : testEnv.unauthenticatedContext().firestore(DATABASE_ID);

const pastTs = () => new Date(Date.now() - 1000);

describe('XAKHILENDRA Pro Firestore Security Rules', () => {
  it('denies unauthenticated access to all collections', async () => {
    const anonDb = dbFor(null);
    await assertFails(anonDb.doc('users/alice').get());
    await assertFails(anonDb.doc('publicProfiles/alice').get());
    await assertFails(anonDb.doc('chatRooms/global_market_talk').get());
    await assertFails(anonDb.doc('leaderboard/alice').get());
  });

  it('enforces owner-only read/write on private user accounts and orders', async () => {
    const aliceDb = dbFor('alice');
    const bobDb = dbFor('bob');

    await assertSucceeds(
      aliceDb.doc('users/alice').set({
        uid: 'alice',
        displayName: 'Alice Trader',
        funds: 100000,
        updatedAt: pastTs(),
      })
    );
    await assertSucceeds(aliceDb.doc('users/alice').get());
    await assertFails(bobDb.doc('users/alice').get());
    await assertFails(
      bobDb.doc('users/alice').set({
        uid: 'alice',
        displayName: 'Hacked',
        funds: 999999,
        updatedAt: pastTs(),
      })
    );

    await assertSucceeds(
      aliceDb.doc('users/alice/orders/ord1').set({
        orderId: 'ord1',
        symbol: 'RELIANCE',
        side: 'BUY',
        quantity: 5,
        price: 2945.0,
        orderType: 'Market',
        productType: 'Delivery',
        status: 'Executed',
        createdAt: pastTs(),
      })
    );
    await assertFails(bobDb.doc('users/alice/orders/ord1').get());
  });

  it('allows public chat messages by author only and reactions by other members', async () => {
    const aliceDb = dbFor('alice');
    const bobDb = dbFor('bob');

    await assertSucceeds(
      aliceDb.doc('chatRooms/global_market_talk').set({
        roomId: 'global_market_talk',
        name: 'Market Talk',
        type: 'global',
        symbol: '',
        participants: [],
        lastMessage: 'Welcome',
        lastMessageAt: pastTs(),
      })
    );

    await assertSucceeds(
      aliceDb.doc('chatRooms/global_market_talk/messages/m1').set({
        senderId: 'alice',
        senderName: 'Alice',
        senderInitial: 'A',
        text: 'Watching $TCS today',
        edited: false,
        deleted: false,
        reactions: {},
        readBy: ['alice'],
        createdAt: pastTs(),
      })
    );

    await assertFails(
      bobDb.doc('chatRooms/global_market_talk/messages/m2').set({
        senderId: 'alice',
        senderName: 'Alice',
        senderInitial: 'A',
        text: 'Spoofed',
        edited: false,
        deleted: false,
        createdAt: pastTs(),
      })
    );

    await assertSucceeds(
      bobDb.doc('chatRooms/global_market_talk/messages/m1').update({
        reactions: { '👍': ['bob'] },
        readBy: ['alice', 'bob'],
      })
    );
    await assertFails(
      bobDb.doc('chatRooms/global_market_talk/messages/m1').update({
        text: 'Tampered by Bob',
      })
    );
    await assertFails(
      bobDb.doc('chatRooms/global_market_talk/messages/m1').delete()
    );

    await assertSucceeds(
      aliceDb.doc('chatRooms/global_market_talk/messages/m1').update({
        text: 'Watching $TCS and $INFY',
        edited: true,
      })
    );
    await assertSucceeds(
      aliceDb.doc('chatRooms/global_market_talk/messages/m1').delete()
    );
  });

  it('restricts 1-to-1 DM rooms and messages strictly to participants', async () => {
    const aliceDb = dbFor('alice');
    const bobDb = dbFor('bob');
    const charlieDb = dbFor('charlie');

    await assertSucceeds(
      aliceDb.doc('chatRooms/dm_alice_bob').set({
        roomId: 'dm_alice_bob',
        name: 'Alice & Bob',
        type: 'dm',
        participants: ['alice', 'bob'],
        lastMessage: 'Hi',
        lastMessageAt: pastTs(),
      })
    );

    await assertSucceeds(bobDb.doc('chatRooms/dm_alice_bob').get());
    await assertFails(charlieDb.doc('chatRooms/dm_alice_bob').get());

    await assertSucceeds(
      bobDb.doc('chatRooms/dm_alice_bob/messages/dm1').set({
        senderId: 'bob',
        senderName: 'Bob',
        senderInitial: 'B',
        text: 'Hey Alice!',
        edited: false,
        deleted: false,
        createdAt: pastTs(),
      })
    );
    await assertFails(charlieDb.doc('chatRooms/dm_alice_bob/messages/dm1').get());
  });

  it('allows opt-in leaderboard writes only by owner and reports by reporter', async () => {
    const aliceDb = dbFor('alice');
    const bobDb = dbFor('bob');

    await assertSucceeds(
      aliceDb.doc('leaderboard/alice').set({
        uid: 'alice',
        displayName: 'Alice',
        avatarInitial: 'A',
        returnPct: 12.5,
        winRate: 64.0,
        totalTrades: 14,
        weekId: '2026-W48',
        updatedAt: pastTs(),
      })
    );
    await assertSucceeds(bobDb.doc('leaderboard/alice').get());
    await assertFails(
      bobDb.doc('leaderboard/alice').set({
        uid: 'alice',
        displayName: 'Fake',
        avatarInitial: 'F',
        returnPct: 999.0,
        winRate: 100.0,
        totalTrades: 1,
        weekId: '2026-W48',
        updatedAt: pastTs(),
      })
    );

    await assertSucceeds(
      bobDb.doc('chatReports/rep1').set({
        reporterId: 'bob',
        reportedUserId: 'spammer',
        roomId: 'global_market_talk',
        messageId: 'm99',
        reason: 'Guaranteed profit telegram spam',
        createdAt: pastTs(),
      })
    );
    await assertFails(aliceDb.doc('chatReports/rep1').get());
  });
});
