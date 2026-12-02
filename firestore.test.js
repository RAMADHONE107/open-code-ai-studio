const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_dev_01";
const BOB_UID = "bob_dev_02";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validChatPayload(uid, now) {
  return {
    userId: uid,
    title: "Kotlin Compose Architecture",
    providerId: "gemini_ai_logic",
    modelId: "gemini-3.8-flash",
    systemInstruction: "You are a senior engineer.",
    temperature: 0.7,
    topP: 0.95,
    topK: 40,
    maxOutputTokens: 4096,
    jsonMode: false,
    functionCallingEnabled: false,
    safetyLevel: "BLOCK_MEDIUM_AND_ABOVE",
    messageCount: 0,
    lastMessagePreview: "",
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/chats`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/chats`).doc("chat_1").set(validChatPayload(ALICE_UID, now))
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/prompts`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/projects`).get());
});

test("Owner can create, update, list, and delete ChatSessions and ChatMessages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/chats`).doc("chat_1").set(validChatPayload(ALICE_UID, created))
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/chats`).get());

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/chats`).doc("chat_1").update({
      title: "Updated Title",
      messageCount: 2,
      lastMessagePreview: "Here is the code...",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/chats/chat_1/messages`).doc("msg_1").set({
      userId: ALICE_UID,
      role: "user",
      content: "Build a REST client in Kotlin",
      attachmentName: "spec.md",
      attachmentType: "text/markdown",
      tokenEstimate: 12,
      latencyMs: 0,
      createdAt: created,
    })
  );

  // Reject ghost field / @DocumentId 'id' leak / immutable createdAt change
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/chats`).doc("chat_2").set({
      ...validChatPayload(ALICE_UID, created),
      id: "chat_2",
    })
  );
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/chats`).doc("chat_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Reject future timestamp
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/chats`).doc("chat_3").set(
      validChatPayload(ALICE_UID, new Date(Date.now() + 60000))
    )
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's workspace", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/prompts`).doc("prompt_1").set({
      userId: ALICE_UID,
      title: "Code Reviewer",
      category: "Engineering",
      systemInstruction: "Review carefully.",
      promptBody: "Inspect this PR for security bugs.",
      tags: ["security", "review"],
      recommendedModel: "gemini-3.8-flash",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection(`users/${ALICE_UID}/prompts`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/prompts`).doc("prompt_1").get());
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/prompts`).doc("prompt_1").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection(`users/${ALICE_UID}/prompts`).doc("prompt_1").delete());
});

test("Owner can manage StudioProjects, ProjectFiles, AgentConfigs, and AgentSessions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/projects`).doc("proj_1").set({
      userId: ALICE_UID,
      name: "Agent Gateway",
      description: "Open source bridge",
      framework: "Kotlin / Compose",
      entryFile: "Main.kt",
      fileCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/projects/proj_1/files`).doc("file_1").set({
      userId: ALICE_UID,
      path: "Main.kt",
      language: "kotlin",
      content: "fun main() = println(\"Open Code Studio\")",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/agents`).doc("agent_opencode").set({
      userId: ALICE_UID,
      name: "Local OpenCode",
      agentType: "OPENCODE",
      endpointUrl: "http://10.0.2.2:4096",
      workspacePath: "/workspace/app",
      modelOverride: "anthropic/claude-sonnet-4",
      authMode: "BASIC",
      notes: "Connected via opencode serve",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/agentSessions`).doc("sess_1").set({
      userId: ALICE_UID,
      agentId: "agent_opencode",
      agentType: "OPENCODE",
      externalSessionId: "oc_sess_abc",
      title: "Refactor Auth Layer",
      status: "ACTIVE",
      lastSummary: "Session created",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Invalid agentType rejected
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/agents`).doc("agent_bad").set({
      userId: ALICE_UID,
      name: "Bad Agent",
      agentType: "UNKNOWN_TYPE",
      endpointUrl: "http://localhost:8000",
      workspacePath: "",
      modelOverride: "",
      authMode: "NONE",
      notes: "",
      createdAt: now,
      updatedAt: now,
    })
  );
});
