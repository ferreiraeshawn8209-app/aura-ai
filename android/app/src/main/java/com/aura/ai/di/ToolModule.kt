package com.aura.ai.di

import com.aura.ai.agent.tool.CalculatorTool
import com.aura.ai.agent.tool.SetTimerTool
import com.aura.ai.agent.tool.CreateCalendarReminderTool
import com.aura.ai.agent.tool.BuildWebAppTool
import com.aura.ai.agent.tool.AnalyzeImportedFinancesTool
import com.aura.ai.agent.tool.DemoMarketPriceTool
import com.aura.ai.agent.tool.PlaceDemoTradeTool
import com.aura.ai.agent.tool.ReadDemoTradingBalancesTool
import com.aura.ai.agent.tool.ReadPublicWebpageTool
import com.aura.ai.agent.tool.SearchPublicWebTool
import com.aura.ai.agent.tool.StartGpsNavigationTool
import com.aura.ai.agent.tool.DialPhoneNumberTool
import com.aura.ai.agent.tool.ComposeTextMessageTool
import com.aura.ai.agent.tool.ComposeEmailTool
import com.aura.ai.agent.tool.DeviceStatusTool
import com.aura.ai.agent.tool.LaunchInstalledAppTool
import com.aura.ai.agent.tool.ScanInstalledAppsTool
import com.aura.ai.agent.tool.OpenAppSettingsTool
import com.aura.ai.agent.tool.DateTimeTool
import com.aura.ai.agent.tool.GitHubInspectRepositoryTool
import com.aura.ai.agent.tool.GitHubReadFileTool
import com.aura.ai.agent.tool.GitHubCompareRefsTool
import com.aura.ai.agent.tool.GitHubCodeChangePullRequestTool
import com.aura.ai.agent.tool.DispatchGitHubWorkflowTool
import com.aura.ai.agent.tool.MergeGitHubPullRequestTool
import com.aura.ai.agent.tool.PublishBuiltWebAppTool
import com.aura.ai.agent.tool.RunGitHubProjectWorkflowTool
import com.aura.ai.agent.tool.CheckGitHubWorkflowTool
import com.aura.ai.agent.tool.CreateImageTool
import com.aura.ai.agent.tool.CreateVideoTool
import com.aura.ai.agent.tool.ManageMusicLibraryTool
import com.aura.ai.agent.tool.LearnFromWebpageTool
import com.aura.ai.agent.tool.SetHandsFreeModeTool
import com.aura.ai.agent.tool.StartPhoneCallTool
import com.aura.ai.agent.tool.SendTextMessageTool
import com.aura.ai.agent.tool.ReadRecentCommunicationPreviewsTool
import com.aura.ai.agent.tool.ReadGmailInboxTool
import com.aura.ai.agent.tool.SendGmailEmailTool
import com.aura.ai.agent.tool.ControlVirtualDjTool
import com.aura.ai.agent.tool.ControlWindowsDesktopTool
import com.aura.ai.agent.tool.BrowserAutomationTool
import com.aura.ai.agent.tool.CallContactTool
import com.aura.ai.agent.tool.TextSavedContactTool
import com.aura.ai.agent.tool.OpenWhatsAppTool
import com.aura.ai.agent.tool.ComposeWhatsAppMessageTool
import com.aura.ai.agent.tool.WhatsAppSavedContactTool
import com.aura.ai.agent.tool.PhoneHardwareTool
import com.aura.ai.agent.tool.RecallMemoryTool
import com.aura.ai.agent.tool.RecallSkillTool
import com.aura.ai.agent.tool.RememberTool
import com.aura.ai.agent.tool.Tool
import com.aura.ai.androidcontrol.device.AndroidPhoneHardwareController
import com.aura.ai.androidcontrol.device.PhoneHardwareController
import dagger.Binds
import dagger.Module
import dagger.multibindings.IntoSet
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class ToolModule {
    @Binds abstract fun phoneHardwareController(controller: AndroidPhoneHardwareController): PhoneHardwareController
    @Binds @IntoSet abstract fun recallMemory(tool: RecallMemoryTool): Tool
    @Binds @IntoSet abstract fun remember(tool: RememberTool): Tool
    @Binds @IntoSet abstract fun recallSkill(tool: RecallSkillTool): Tool
    @Binds @IntoSet abstract fun dateTime(tool: DateTimeTool): Tool
    @Binds @IntoSet abstract fun calculator(tool: CalculatorTool): Tool
    @Binds @IntoSet abstract fun setTimer(tool: SetTimerTool): Tool
    @Binds @IntoSet abstract fun createCalendarReminder(tool: CreateCalendarReminderTool): Tool
    @Binds @IntoSet abstract fun buildWebApp(tool: BuildWebAppTool): Tool
    @Binds @IntoSet abstract fun analyzeImportedFinances(tool: AnalyzeImportedFinancesTool): Tool
    @Binds @IntoSet abstract fun demoMarketPrice(tool: DemoMarketPriceTool): Tool
    @Binds @IntoSet abstract fun placeDemoTrade(tool: PlaceDemoTradeTool): Tool
    @Binds @IntoSet abstract fun readDemoTradingBalances(tool: ReadDemoTradingBalancesTool): Tool
    @Binds @IntoSet abstract fun searchPublicWeb(tool: SearchPublicWebTool): Tool
    @Binds @IntoSet abstract fun readPublicWebpage(tool: ReadPublicWebpageTool): Tool
    @Binds @IntoSet abstract fun startGpsNavigation(tool: StartGpsNavigationTool): Tool
    @Binds @IntoSet abstract fun dialPhoneNumber(tool: DialPhoneNumberTool): Tool
    @Binds @IntoSet abstract fun composeTextMessage(tool: ComposeTextMessageTool): Tool
    @Binds @IntoSet abstract fun composeEmail(tool: ComposeEmailTool): Tool
    @Binds @IntoSet abstract fun deviceStatus(tool: DeviceStatusTool): Tool
    @Binds @IntoSet abstract fun launchInstalledApp(tool: LaunchInstalledAppTool): Tool
    @Binds @IntoSet abstract fun scanInstalledApps(tool: ScanInstalledAppsTool): Tool
    @Binds @IntoSet abstract fun openAppSettings(tool: OpenAppSettingsTool): Tool
    @Binds @IntoSet abstract fun inspectGitHubRepository(tool: GitHubInspectRepositoryTool): Tool
    @Binds @IntoSet abstract fun readGitHubFile(tool: GitHubReadFileTool): Tool
    @Binds @IntoSet abstract fun compareGitHubRefs(tool: GitHubCompareRefsTool): Tool
    @Binds @IntoSet abstract fun createGitHubCodeChangePullRequest(tool: GitHubCodeChangePullRequestTool): Tool
    @Binds @IntoSet abstract fun dispatchGitHubWorkflow(tool: DispatchGitHubWorkflowTool): Tool
    @Binds @IntoSet abstract fun mergeGitHubPullRequest(tool: MergeGitHubPullRequestTool): Tool
    @Binds @IntoSet abstract fun publishBuiltWebApp(tool: PublishBuiltWebAppTool): Tool
    @Binds @IntoSet abstract fun runGitHubWorkflow(tool: RunGitHubProjectWorkflowTool): Tool
    @Binds @IntoSet abstract fun checkGitHubWorkflow(tool: CheckGitHubWorkflowTool): Tool
    @Binds @IntoSet abstract fun createImage(tool: CreateImageTool): Tool
    @Binds @IntoSet abstract fun createVideo(tool: CreateVideoTool): Tool
    @Binds @IntoSet abstract fun manageMusicLibrary(tool: ManageMusicLibraryTool): Tool
    @Binds @IntoSet abstract fun learnSkillFromWebpage(tool: LearnFromWebpageTool): Tool
    @Binds @IntoSet abstract fun setHandsFreeMode(tool: SetHandsFreeModeTool): Tool
    @Binds @IntoSet abstract fun startPhoneCall(tool: StartPhoneCallTool): Tool
    @Binds @IntoSet abstract fun sendTextMessage(tool: SendTextMessageTool): Tool
    @Binds @IntoSet abstract fun callSavedContact(tool: CallContactTool): Tool
    @Binds @IntoSet abstract fun textSavedContact(tool: TextSavedContactTool): Tool
    @Binds @IntoSet abstract fun openWhatsApp(tool: OpenWhatsAppTool): Tool
    @Binds @IntoSet abstract fun composeWhatsAppMessage(tool: ComposeWhatsAppMessageTool): Tool
    @Binds @IntoSet abstract fun composeWhatsAppSavedContact(tool: WhatsAppSavedContactTool): Tool
    @Binds @IntoSet abstract fun readRecentCommunicationPreviews(tool: ReadRecentCommunicationPreviewsTool): Tool
    @Binds @IntoSet abstract fun readGmailInbox(tool: ReadGmailInboxTool): Tool
    @Binds @IntoSet abstract fun sendGmailEmail(tool: SendGmailEmailTool): Tool
    @Binds @IntoSet abstract fun controlVirtualDj(tool: ControlVirtualDjTool): Tool
    @Binds @IntoSet abstract fun controlWindowsDesktop(tool: ControlWindowsDesktopTool): Tool
    @Binds @IntoSet abstract fun controlBrowser(tool: BrowserAutomationTool): Tool
    @Binds @IntoSet abstract fun controlPhoneHardware(tool: PhoneHardwareTool): Tool
}
