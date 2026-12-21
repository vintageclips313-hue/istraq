const { describe, it, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');

const PROJECT_ID = 'gen-lang-client-0853042310';
const DB_ID = 'ai-studio-android-b93743d9-5653-4968-bd48-340f0a480656';

const [host, portStr] = (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085').split(':');
const port = Number(portStr);

let testEnv;

function pastDate(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

function validSettings(userId, overrides = {}) {
  const past = pastDate();
  return {
    userId,
    removeHamza: false,
    riddlesModeEnabled: false,
    useGoogleSearch: true,
    useLocalOcrForImages: false,
    thinkingMode: 'AUTO_SMART',
    voiceInputMode: 'STT_FIRST',
    screenCaptureMode: 'ACCESSIBILITY_FIRST',
    autoStopOnSilence: true,
    manualTopic: 'تلقائي',
    totalQuestionsCount: 0,
    version: 1,
    updatedAtClientMs: Date.now() - 2000,
    deviceId: 'dev_a',
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validHistory(userId, overrides = {}) {
  const past = pastDate();
  return {
    userId,
    topic: 'جغرافيا',
    answer: 'الرياض',
    heard: 'ما عاصمة السعودية',
    elapsedMs: 1200,
    deleted: false,
    version: 1,
    updatedAtClientMs: Date.now() - 2000,
    deviceId: 'dev_a',
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validExample(userId, overrides = {}) {
  const past = pastDate();
  return {
    userId,
    heard: 'حيوان يبدأ بحرف م',
    topic: 'أحياء',
    answer: 'مها',
    wrongAnswer: 'موز',
    rejectedAnswers: ['موز'],
    correction: true,
    deleted: false,
    version: 1,
    updatedAtClientMs: Date.now() - 2000,
    deviceId: 'dev_a',
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validTopic(userId, overrides = {}) {
  const past = pastDate();
  return {
    userId,
    name: 'عواصم',
    patterns: ['ما عاصمة'],
    hitCount: 3,
    fromFile: false,
    description: 'أسئلة العواصم',
    answerFormat: 'كلمة واحدة',
    letterRule: '',
    deleted: false,
    version: 1,
    updatedAtClientMs: Date.now() - 2000,
    deviceId: 'dev_a',
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validGuide(userId, overrides = {}) {
  const past = pastDate();
  return {
    userId,
    fileName: 'pack.json',
    systemInstruction: 'أجب بأقصر إجابة عربية مباشرة.',
    deleted: false,
    version: 1,
    updatedAtClientMs: Date.now() - 2000,
    deviceId: 'dev_a',
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host,
      port,
      database: DB_ID,
      rules: fs.readFileSync('firestore.rules', 'utf8'),
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

describe('Firestore Phase 1B Zero-Trust Sync Rules', () => {
  it('denies unauthenticated access to all sync collections', async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore(DB_ID);
    for (const [col, doc, data] of [
      ['settings', 'default', validSettings('alice')],
      ['history', 'h1', validHistory('alice')],
      ['examples', 'e1', validExample('alice')],
      ['topics', 't1', validTopic('alice')],
      ['guides', 'active', validGuide('alice')],
    ]) {
      const ref = anonDb.collection('users').doc('alice').collection(col).doc(doc);
      await assertFails(ref.get());
      await assertFails(ref.set(data));
    }
  });

  it('allows owner full CRUD across settings, history, examples, topics, and guides with version increment', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore(DB_ID);
    const sRef = aliceDb.collection('users').doc('alice').collection('settings').doc('default');
    await assertSucceeds(sRef.set(validSettings('alice')));
    await assertSucceeds(sRef.update({ riddlesModeEnabled: true, version: 2, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) }));

    const hRef = aliceDb.collection('users').doc('alice').collection('history').doc('h_1');
    await assertSucceeds(hRef.set(validHistory('alice')));
    await assertSucceeds(hRef.update({ deleted: true, version: 2, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) }));

    const eRef = aliceDb.collection('users').doc('alice').collection('examples').doc('e_1');
    await assertSucceeds(eRef.set(validExample('alice')));
    await assertSucceeds(eRef.update({ answer: 'ماموث', version: 2, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) }));

    const tRef = aliceDb.collection('users').doc('alice').collection('topics').doc('t_1');
    await assertSucceeds(tRef.set(validTopic('alice')));
    await assertSucceeds(tRef.update({ hitCount: 4, version: 2, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) }));

    const gRef = aliceDb.collection('users').doc('alice').collection('guides').doc('active');
    await assertSucceeds(gRef.set(validGuide('alice')));
    await assertSucceeds(gRef.update({ deleted: true, version: 2, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) }));

    await assertSucceeds(aliceDb.collection('users').doc('alice').collection('history').get());
    await assertSucceeds(hRef.delete());
    await assertSucceeds(eRef.delete());
    await assertSucceeds(tRef.delete());
    await assertSucceeds(gRef.delete());
    await assertSucceeds(sRef.delete());
  });

  it('strictly isolates two accounts across all collections', async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore(DB_ID);
      await db.collection('users').doc('alice').collection('settings').doc('default').set(validSettings('alice'));
      await db.collection('users').doc('alice').collection('history').doc('h_1').set(validHistory('alice'));
      await db.collection('users').doc('alice').collection('examples').doc('e_1').set(validExample('alice'));
      await db.collection('users').doc('alice').collection('topics').doc('t_1').set(validTopic('alice'));
      await db.collection('users').doc('alice').collection('guides').doc('active').set(validGuide('alice'));
    });

    const bobDb = testEnv.authenticatedContext('bob').firestore(DB_ID);
    for (const [col, doc] of [
      ['settings', 'default'],
      ['history', 'h_1'],
      ['examples', 'e_1'],
      ['topics', 't_1'],
      ['guides', 'active'],
    ]) {
      const ref = bobDb.collection('users').doc('alice').collection(col).doc(doc);
      await assertFails(ref.get());
      await assertFails(bobDb.collection('users').doc('alice').collection(col).get());
      await assertFails(ref.delete());
    }
  });

  it('rejects ghost fields (apiKey, token, email, isAdmin), oversized guides, and version downgrade', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore(DB_ID);
    await assertFails(aliceDb.collection('users').doc('alice').collection('settings').doc('default').set(validSettings('alice', { apiKey: 'AIzaTest' })));
    await assertFails(aliceDb.collection('users').doc('alice').collection('history').doc('h1').set(validHistory('alice', { email: 'a@b.com' })));
    await assertFails(aliceDb.collection('users').doc('alice').collection('examples').doc('e1').set(validExample('alice', { token: 't' })));
    await assertFails(aliceDb.collection('users').doc('alice').collection('topics').doc('t1').set(validTopic('alice', { isAdmin: true })));
    await assertFails(aliceDb.collection('users').doc('alice').collection('guides').doc('active').set(validGuide('alice', { systemInstruction: 'أ'.repeat(16001) })));

    const hRef = aliceDb.collection('users').doc('alice').collection('history').doc('h_ver');
    await assertSucceeds(hRef.set(validHistory('alice', { version: 3 })));
    await assertFails(hRef.update({ version: 2, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) }));
    await assertFails(hRef.update({ createdAt: pastDate(10000), version: 4, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) }));
  });

  it('denies arbitrary subcollections such as apiKeys, ocr, or models', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore(DB_ID);
    await assertFails(aliceDb.collection('users').doc('alice').collection('apiKeys').doc('gemini').set({ key: 'x' }));
    await assertFails(aliceDb.collection('users').doc('alice').collection('ocr').doc('ara').set({ blob: 'x' }));
    await assertFails(aliceDb.collection('users').doc('alice').collection('lexicons').doc('db').set({ blob: 'x' }));
  });

  it('rejects extreme future clock skew, same-version updates, spoofed userId, arbitrary settings/guides IDs, and history tombstone resurrection', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore(DB_ID);

    // Extreme future updatedAtClientMs (+1 hour > 5 min skew ceiling)
    await assertFails(
      aliceDb.collection('users').doc('alice').collection('history').doc('h_skew').set(
        validHistory('alice', { updatedAtClientMs: Date.now() + 3_600_000 })
      )
    );

    // Spoofed userId inside doc body
    await assertFails(
      aliceDb.collection('users').doc('alice').collection('history').doc('h_spoof').set(
        validHistory('bob')
      )
    );

    // Arbitrary doc IDs blocked on settings & guides
    await assertFails(
      aliceDb.collection('users').doc('alice').collection('settings').doc('extra').set(validSettings('alice'))
    );
    await assertFails(
      aliceDb.collection('users').doc('alice').collection('guides').doc('extra').set(validGuide('alice'))
    );

    // Invalid enum values and oversized fields
    await assertFails(
      aliceDb.collection('users').doc('alice').collection('settings').doc('default').set(
        validSettings('alice', { thinkingMode: 'ULTRA_FAKE' })
      )
    );
    await assertFails(
      aliceDb.collection('users').doc('alice').collection('history').doc('h_big').set(
        validHistory('alice', { answer: 'أ'.repeat(2001) })
      )
    );

    // Same-version update rejected (strictly monotonic version > existing)
    const eRef = aliceDb.collection('users').doc('alice').collection('examples').doc('e_strict');
    await assertSucceeds(eRef.set(validExample('alice', { version: 2 })));
    await assertFails(
      eRef.update({ answer: 'تعديل مكرر', version: 2, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) })
    );
    await assertSucceeds(
      eRef.update({ answer: 'تعديل أحدث', version: 3, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) })
    );

    // History tombstone is permanent (cannot resurrect deleted: true -> false even on higher version)
    const hRef = aliceDb.collection('users').doc('alice').collection('history').doc('h_tomb');
    await assertSucceeds(hRef.set(validHistory('alice', { version: 1, deleted: false })));
    await assertSucceeds(
      hRef.update({ deleted: true, version: 2, updatedAtClientMs: Date.now() - 500, updatedAt: pastDate(500) })
    );
    await assertFails(
      hRef.update({ deleted: false, version: 3, updatedAtClientMs: Date.now() - 200, updatedAt: pastDate(200) })
    );

    // Spoofed userId change on update rejected
    await assertFails(
      eRef.update({ userId: 'bob', version: 4, updatedAtClientMs: Date.now() - 200, updatedAt: pastDate(200) })
    );
  });
});
