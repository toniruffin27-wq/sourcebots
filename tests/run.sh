#!/usr/bin/env bash
# SourceBots JVM unit tests (no Android SDK). Same suite CI and local both run.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
UT="${TMPDIR:-/tmp}/sb-ut"
JSON="${TMPDIR:-/tmp}/sb-json.jar"
rm -rf "$UT"
mkdir -p "$UT"
if [ -f tests/libs/json-20240303.jar ]; then
  cp tests/libs/json-20240303.jar "$JSON"
else
  curl -fsSL --retry 5 --retry-delay 3 --retry-all-errors -o "$JSON" https://repo1.maven.org/maven2/org/json/json/20240303/json-20240303.jar
fi

j() { javac -encoding UTF-8 -d "$UT" "$@"; }
r() { java -cp "$UT" "$@"; }
rj() { java -cp "$UT:$JSON" "$@"; }

j app/src/main/java/com/sourcebots/app/UpdateLogic.java app/src/main/java/com/sourcebots/app/BuildLogic.java app/src/main/java/com/sourcebots/app/SourceCloudBridge.java app/src/main/java/com/sourcebots/app/BuildGuard.java app/src/main/java/com/sourcebots/app/SealedBox.java app/src/main/java/com/sourcebots/app/HelperLogic.java app/src/main/java/com/sourcebots/app/HandsLogic.java app/src/main/java/com/sourcebots/app/SchedLogic.java app/src/main/java/com/sourcebots/app/ShareLogic.java app/src/main/java/com/sourcebots/app/BrainCycle.java app/src/main/java/com/sourcebots/app/ModelCycle.java tests/ModelCycleTest.java tests/ShareLogicTest.java tests/BrainCycleTest.java tests/BuildLogicTest.java tests/BuildGuardTest.java tests/UpdateLogicTest.java tests/HandsLogicTest.java tests/SchedLogicTest.java
r com.sourcebots.app.BuildLogicTest
r com.sourcebots.app.BuildGuardTest
r com.sourcebots.app.UpdateLogicTest
r com.sourcebots.app.HandsLogicTest
r com.sourcebots.app.ShareLogicTest
r com.sourcebots.app.BrainCycleTest
r com.sourcebots.app.ModelCycleTest

j app/src/main/java/com/sourcebots/app/Actions.java tests/ParserTest.java
r com.sourcebots.app.ParserTest

j app/src/main/java/com/sourcebots/app/DialogueLogic.java app/src/main/java/com/sourcebots/app/ConversationStyle.java app/src/main/java/com/sourcebots/app/VoiceText.java tests/DialogueLogicTest.java
r com.sourcebots.app.DialogueLogicTest

j app/src/main/java/com/sourcebots/app/FloatLogic.java tests/FloatLogicTest.java
r com.sourcebots.app.FloatLogicTest

j app/src/main/java/com/sourcebots/app/HelperLogic.java tests/HelperLogicTest.java
r com.sourcebots.app.HelperLogicTest

j app/src/main/java/com/sourcebots/app/HelperLogic.java app/src/main/java/com/sourcebots/app/SchedLogic.java app/src/main/java/com/sourcebots/app/VaultLogic.java app/src/main/java/com/sourcebots/app/SafetyPolicy.java tests/SafetyPolicyTest.java
r com.sourcebots.app.SafetyPolicyTest

j app/src/main/java/com/sourcebots/app/HelperLogic.java app/src/main/java/com/sourcebots/app/SchedLogic.java app/src/main/java/com/sourcebots/app/SafetyPolicy.java app/src/main/java/com/sourcebots/app/ExtrasLogic.java tests/ExtrasLogicTest.java
r com.sourcebots.app.ExtrasLogicTest

j app/src/main/java/com/sourcebots/app/FeatureList.java tests/FeatureListTest.java
r com.sourcebots.app.FeatureListTest

j -cp "$UT:$JSON" app/src/main/java/com/sourcebots/app/DialogueStream.java app/src/main/java/com/sourcebots/app/SourceCloudBridge.java tests/DialogueStreamTest.java
rj com.sourcebots.app.DialogueStreamTest

j -cp "$UT:$JSON" app/src/main/java/com/sourcebots/app/ConnSpec.java app/src/main/java/com/sourcebots/app/VaultLogic.java tests/VaultLogicTest.java tests/VaultConnTest.java tests/ConnSpecTest.java
r com.sourcebots.app.VaultLogicTest
rj com.sourcebots.app.VaultConnTest
rj com.sourcebots.app.ConnSpecTest

j app/src/main/java/com/sourcebots/app/PayLogic.java tests/PayLogicTest.java
TZ=America/New_York r com.sourcebots.app.PayLogicTest
TZ=UTC r com.sourcebots.app.PayLogicTest

j -cp "$JSON" app/src/main/java/com/sourcebots/app/RundownLogic.java app/src/main/java/com/sourcebots/app/UpdateLogic.java tests/RundownLogicTest.java
TZ=America/New_York rj com.sourcebots.app.RundownLogicTest
TZ=UTC rj com.sourcebots.app.RundownLogicTest

j app/src/main/java/com/sourcebots/app/BotMatch.java app/src/main/java/com/sourcebots/app/HandoffLogic.java app/src/main/java/com/sourcebots/app/UpdateLogic.java app/src/main/java/com/sourcebots/app/ShareLogic.java tests/HandoffTest.java
r com.sourcebots.app.HandoffTest
TZ=America/New_York r com.sourcebots.app.SchedLogicTest
TZ=UTC r com.sourcebots.app.SchedLogicTest

j app/src/main/java/com/sourcebots/app/AppVersion.java app/src/main/java/com/sourcebots/app/SuiteStyle.java app/src/main/java/com/sourcebots/app/VoiceText.java app/src/main/java/com/sourcebots/app/SourceVoice.java tests/VoiceTextTest.java tests/SourceVoiceTest.java tests/ThemeTokensTest.java
r com.sourcebots.app.VoiceTextTest
r com.sourcebots.app.SourceVoiceTest
r com.sourcebots.app.ThemeTokensTest

j app/src/main/java/com/sourcebots/app/UpdateLogic.java app/src/main/java/com/sourcebots/app/BuildLogic.java app/src/main/java/com/sourcebots/app/SourceCloudBridge.java app/src/main/java/com/sourcebots/app/BuildGuard.java app/src/main/java/com/sourcebots/app/BuildPolicy.java app/src/main/java/com/sourcebots/app/Actions.java tests/BuildPolicyTest.java tests/FilterIntegrityTest.java
r com.sourcebots.app.BuildPolicyTest
r com.sourcebots.app.FilterIntegrityTest

j -cp "$UT:$JSON" app/src/main/java/com/sourcebots/app/AppVersion.java app/src/main/java/com/sourcebots/app/SelfHealingCi.java app/src/main/java/com/sourcebots/app/UpdateLogic.java app/src/main/java/com/sourcebots/app/BuildGuard.java app/src/main/java/com/sourcebots/app/BuildLogic.java app/src/main/java/com/sourcebots/app/SourceCloudBridge.java app/src/main/java/com/sourcebots/app/EcosystemTrust.java app/src/main/java/com/sourcebots/app/EcosystemQuery.java app/src/main/java/com/sourcebots/app/EcosystemBusLogic.java app/src/main/java/com/sourcebots/app/LongMemory.java app/src/main/java/com/sourcebots/app/DeletionAudit.java app/src/main/java/com/sourcebots/app/PdfText.java app/src/main/java/com/sourcebots/app/BotRuntime.java app/src/main/java/com/sourcebots/app/BotHttpServer.java app/src/main/java/com/sourcebots/app/LockSession.java tests/BotRuntimeTest.java tests/BotHttpServerTest.java tests/SelfHealingCiTest.java tests/EcosystemBusTest.java tests/PdfTextTest.java
rj com.sourcebots.app.BotRuntimeTest
rj com.sourcebots.app.BotHttpServerTest
rj com.sourcebots.app.SelfHealingCiTest
rj com.sourcebots.app.EcosystemBusTest
rj com.sourcebots.app.PdfTextTest

j -cp "$JSON" app/src/main/java/com/sourcebots/app/SourceCloudBridge.java app/src/main/java/com/sourcebots/app/ConversationStyle.java app/src/main/java/com/sourcebots/app/SettingsPages.java app/src/main/java/com/sourcebots/app/VoiceText.java app/src/main/java/com/sourcebots/app/BuildLogic.java app/src/main/java/com/sourcebots/app/UpdateLogic.java app/src/main/java/com/sourcebots/app/BuildGuard.java tests/V0816UpgradeTest.java tests/SettingsPagesTest.java
rj com.sourcebots.app.V0816UpgradeTest
r com.sourcebots.app.SettingsPagesTest

j tests/LockHashTest.java
java -cp "$UT" LockHashTest

j -cp "$UT:$JSON" app/src/main/java/com/sourcebots/app/AppVersion.java app/src/main/java/com/sourcebots/app/FeatureList.java tests/V0817ProductionTest.java tests/V0818ExtrasTest.java
rj com.sourcebots.app.V0817ProductionTest
rj com.sourcebots.app.V0818ExtrasTest

# v0.9.0 ecosystem protocol, issue bus, branch policy and lock policy
j -cp "$UT:$JSON" app/src/main/java/com/sourcebots/app/EcosystemProtocol.java app/src/main/java/com/sourcebots/app/GitHubBranchPolicy.java app/src/main/java/com/sourcebots/app/ConversationThreads.java tests/EcosystemProtocolTest.java
rj com.sourcebots.app.EcosystemProtocolTest

j -cp "$UT:$JSON" app/src/main/java/com/sourcebots/app/EcoIssueEvent.java app/src/main/java/com/sourcebots/app/EcoIssueOutbox.java tests/EcoIssueBusTest.java
rj com.sourcebots.app.EcoIssueBusTest

j -cp "$JSON" app/src/main/java/com/sourcebots/app/GitHubBranchPolicy.java tests/GitHubBranchPolicyTest.java
java -cp "$UT:$JSON" com.sourcebots.app.GitHubBranchPolicyTest

j app/src/main/java/com/sourcebots/app/PayLogic.java app/src/main/java/com/sourcebots/app/LockPolicy.java tests/LockPolicyTest.java
r com.sourcebots.app.LockPolicyTest

j -cp "$UT:$JSON" tests/SourceBotsV090Test.java
rj com.sourcebots.app.SourceBotsV090Test

# v0.9.1 autonomous operation: safe steps run alone, money/delete ask, log + Stop
j -cp "$UT:$JSON" app/src/main/java/com/sourcebots/app/Actions.java app/src/main/java/com/sourcebots/app/HelperLogic.java app/src/main/java/com/sourcebots/app/HandsLogic.java app/src/main/java/com/sourcebots/app/AutonomyPolicy.java app/src/main/java/com/sourcebots/app/AutonomyEngine.java app/src/main/java/com/sourcebots/app/AutonomyLog.java tests/AutonomyTest.java
rj com.sourcebots.app.AutonomyTest

echo "ALL JVM TESTS PASSED"
