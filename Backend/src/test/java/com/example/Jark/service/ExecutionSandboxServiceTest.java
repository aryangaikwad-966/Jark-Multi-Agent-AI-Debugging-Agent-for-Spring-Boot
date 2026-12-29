package com.example.Jark.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.command.CreateContainerResponse;
import com.github.dockerjava.api.command.ExecCreateCmd;
import com.github.dockerjava.api.command.ExecCreateCmdResponse;
import com.github.dockerjava.api.command.ExecStartCmd;
import com.github.dockerjava.api.command.InspectContainerCmd;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.command.InspectExecCmd;
import com.github.dockerjava.api.command.InspectExecResponse;
import com.github.dockerjava.api.command.InspectImageCmd;
import com.github.dockerjava.api.command.InspectImageResponse;
import com.github.dockerjava.api.command.PingCmd;
import com.github.dockerjava.api.command.PullImageCmd;
import com.github.dockerjava.api.command.RemoveContainerCmd;
import com.github.dockerjava.api.command.StartContainerCmd;
import com.github.dockerjava.api.command.StopContainerCmd;
import com.github.dockerjava.api.model.Bind;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.core.command.ExecStartResultCallback;
import com.github.dockerjava.core.command.PullImageResultCallback;

/**
 * Tests {@link ExecutionSandboxService} against a mocked {@link DockerClient}.
 * Docker itself is an interface, so it mocks cleanly on Java 21; no Docker
 * daemon is needed. What cannot be verified without a real daemon — the
 * actual bytes a container writes to stdout/stderr — is not asserted here:
 * with a mocked exec callback the combined output is empty by construction,
 * so these tests verify command dispatch, resource-limit parsing, exit-code
 * handling and lifecycle calls instead.
 */
// Lenient: the shared DockerClient command-chain stubs cover several
// scenarios per test, and a test exercising one path would otherwise trip
// strict-stubbing on stubs belonging to another path.
@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class ExecutionSandboxServiceTest {

    private static final String IMAGE = "openjdk:21-slim";
    private static final String CONTAINER_ID = "container-123";

    @Mock
    private DockerClient dockerClient;
    @Mock
    private CreateContainerCmd createContainerCmd;
    @Mock
    private CreateContainerResponse createContainerResponse;
    @Mock
    private InspectImageCmd inspectImageCmd;
    @Mock
    private InspectImageResponse inspectImageResponse;
    @Mock
    private StartContainerCmd startContainerCmd;
    @Mock
    private ExecCreateCmd execCreateCmd;
    @Mock
    private ExecCreateCmdResponse execCreateCmdResponse;
    @Mock
    private ExecStartCmd execStartCmd;
    @Mock
    private ExecStartResultCallback execCallback;
    @Mock
    private InspectExecCmd inspectExecCmd;
    @Mock
    private InspectExecResponse inspectExecResponse;
    @Mock
    private StopContainerCmd stopContainerCmd;
    @Mock
    private RemoveContainerCmd removeContainerCmd;
    @Mock
    private InspectContainerCmd inspectContainerCmd;
    @Mock
    private InspectContainerResponse inspectContainerResponse;
    @Mock
    private InspectContainerResponse.ContainerState containerState;
    @Mock
    private PullImageCmd pullImageCmd;
    @Mock
    private PullImageResultCallback pullImageCallback;
    @Mock
    private PingCmd pingCmd;

    private ExecutionSandboxService service;

    @BeforeEach
    void setUp() {
        service = new ExecutionSandboxService(dockerClient);
        ReflectionTestUtils.setField(service, "defaultImage", IMAGE);
        ReflectionTestUtils.setField(service, "memoryLimit", "512m");
        ReflectionTestUtils.setField(service, "cpuLimit", "1.0");
        ReflectionTestUtils.setField(service, "timeoutSeconds", 300L);
    }

    @Test
    void spinUpContainer_withExistingImage_startsContainerWithConfiguredLimits(@TempDir Path workspace) {
        stubImagePresent();
        stubContainerCreation();

        String containerId = service.spinUpContainer(workspace.toString(), null);

        assertEquals(CONTAINER_ID, containerId);
        verify(dockerClient).inspectImageCmd(IMAGE);
        verify(dockerClient, never()).pullImageCmd(IMAGE);
        verify(dockerClient).startContainerCmd(CONTAINER_ID);

        ArgumentCaptor<HostConfig> hostConfigCaptor = ArgumentCaptor.forClass(HostConfig.class);
        verify(createContainerCmd).withHostConfig(hostConfigCaptor.capture());
        HostConfig hostConfig = hostConfigCaptor.getValue();
        assertEquals(512L * 1024 * 1024, hostConfig.getMemory().longValue());
        assertEquals(1_000_000_000L, hostConfig.getCpuQuota().longValue());
        assertEquals(1, hostConfig.getBinds().length);
        Bind bind = hostConfig.getBinds()[0];
        assertEquals(workspace.toString(), bind.getPath());
        assertEquals("/workspace", bind.getVolume().getPath());
    }

    @Test
    void spinUpContainer_withMissingImage_pullsImageFirst(@TempDir Path workspace) {
        stubImagePull();
        stubContainerCreation();

        String containerId = service.spinUpContainer(workspace.toString(), null);

        assertEquals(CONTAINER_ID, containerId);
        verify(dockerClient).pullImageCmd(IMAGE);
        verify(pullImageCmd).start();
        verify(dockerClient).startContainerCmd(CONTAINER_ID);
    }

    @Test
    void spinUpContainer_withCustomName_namesContainer(@TempDir Path workspace) {
        stubImagePresent();
        when(createContainerCmd.withName("my-sandbox")).thenReturn(createContainerCmd);
        stubContainerCreation();

        service.spinUpContainer(workspace.toString(), "my-sandbox");

        verify(createContainerCmd).withName("my-sandbox");
    }

    @Test
    void spinUpContainer_whenCreationFails_throwsRuntimeException(@TempDir Path workspace) {
        stubImagePresent();
        stubContainerCreation();
        when(createContainerCmd.exec()).thenThrow(new RuntimeException("daemon error"));

        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> service.spinUpContainer(workspace.toString(), null));
        assertTrue(failure.getMessage().contains("Failed to spin up sandbox container"));
    }

    @Test
    void executeCommand_success_returnsOutput() {
        stubExec(0L, true);

        String output = service.executeCommand(CONTAINER_ID, "echo", "hi");

        assertEquals("", output);
        verify(dockerClient).execCreateCmd(CONTAINER_ID);
        verify(execCreateCmd).withCmd("echo", "hi");
        verify(dockerClient).inspectExecCmd("exec-1");
    }

    @Test
    void executeCommand_nonZeroExit_throwsRuntimeException() {
        stubExec(1L, true);

        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> service.executeCommand(CONTAINER_ID, "echo", "hi"));
        assertTrue(failure.getMessage().contains("Command exited with code 1"));
    }

    @Test
    void executeCommand_timeout_throwsRuntimeException() {
        stubExec(0L, false);

        RuntimeException failure = assertThrows(RuntimeException.class,
                () -> service.executeCommand(CONTAINER_ID, "echo", "hi"));
        assertTrue(failure.getMessage().contains("Command timed out"));
    }

    @Test
    void executeCommandWithResult_nonZeroExit_returnsResultWithoutThrowing() {
        stubExec(3L, true);

        ExecutionSandboxService.CommandResult result =
                service.executeCommandWithResult(CONTAINER_ID, "echo", "hi");

        assertEquals(3, result.exitCode());
        assertEquals("", result.output());
    }

    @Test
    void executeCommandWithResult_timeout_returns124() {
        stubExec(0L, false);

        ExecutionSandboxService.CommandResult result =
                service.executeCommandWithResult(CONTAINER_ID, "echo", "hi");

        assertEquals(124, result.exitCode());
        assertTrue(result.output().contains("timed out"));
    }

    @Test
    void copyWorkspace_existingDirectory_succeeds(@TempDir Path workspace) {
        assertDoesNotThrow(() -> service.copyWorkspace(workspace.toString(), CONTAINER_ID));
    }

    @Test
    void copyWorkspace_missingDirectory_throwsRuntimeException() {
        assertThrows(RuntimeException.class,
                () -> service.copyWorkspace("/no/such/workspace-xyz", CONTAINER_ID));
    }

    @Test
    void destroyContainer_stopsAndRemovesContainer() {
        stubDestroy();

        service.destroyContainer(CONTAINER_ID);

        verify(stopContainerCmd).exec();
        verify(removeContainerCmd).withForce(true);
        verify(removeContainerCmd).exec();
    }

    @Test
    void destroyContainer_stopFailureStillRemovesContainer() {
        stubDestroy();
        when(stopContainerCmd.exec()).thenThrow(new RuntimeException("already stopped"));

        assertDoesNotThrow(() -> service.destroyContainer(CONTAINER_ID));
        verify(removeContainerCmd).exec();
    }

    @Test
    void getContainerStatus_running_returnsStatus() {
        when(dockerClient.inspectContainerCmd(CONTAINER_ID)).thenReturn(inspectContainerCmd);
        when(inspectContainerCmd.exec()).thenReturn(inspectContainerResponse);
        when(inspectContainerResponse.getState()).thenReturn(containerState);
        when(containerState.getStatus()).thenReturn("running");

        assertEquals("running", service.getContainerStatus(CONTAINER_ID));
    }

    @Test
    void getContainerStatus_failure_returnsUnknown() {
        when(dockerClient.inspectContainerCmd(CONTAINER_ID)).thenThrow(new RuntimeException("no such container"));

        assertEquals("unknown", service.getContainerStatus(CONTAINER_ID));
    }

    @Test
    void isDockerAvailable_pingSucceeds_returnsTrue() {
        when(dockerClient.pingCmd()).thenReturn(pingCmd);
        when(pingCmd.exec()).thenReturn(null);

        assertTrue(service.isDockerAvailable());
    }

    @Test
    void isDockerAvailable_pingFails_returnsFalse() {
        when(dockerClient.pingCmd()).thenReturn(pingCmd);
        when(pingCmd.exec()).thenThrow(new RuntimeException("connection refused"));

        assertFalse(service.isDockerAvailable());
    }

    @Test
    void memoryLimit_gigabytes_appliesToHostConfig(@TempDir Path workspace) {
        ReflectionTestUtils.setField(service, "memoryLimit", "2g");
        stubImagePresent();
        stubContainerCreation();

        service.spinUpContainer(workspace.toString(), null);

        assertEquals(2L * 1024 * 1024 * 1024, capturedHostConfig().getMemory().longValue());
    }

    @Test
    void memoryLimit_invalidString_fallsBackToDefault(@TempDir Path workspace) {
        ReflectionTestUtils.setField(service, "memoryLimit", "bogus");
        stubImagePresent();
        stubContainerCreation();

        service.spinUpContainer(workspace.toString(), null);

        assertEquals(512L * 1024 * 1024, capturedHostConfig().getMemory().longValue());
    }

    @Test
    void cpuLimit_twoAndHalfCpu_appliesToHostConfig(@TempDir Path workspace) {
        ReflectionTestUtils.setField(service, "cpuLimit", "2.5");
        stubImagePresent();
        stubContainerCreation();

        service.spinUpContainer(workspace.toString(), null);

        assertEquals(2_500_000_000L, capturedHostConfig().getCpuQuota().longValue());
    }

    @Test
    void cpuLimit_invalidString_fallsBackToDefault(@TempDir Path workspace) {
        ReflectionTestUtils.setField(service, "cpuLimit", "bogus");
        stubImagePresent();
        stubContainerCreation();

        service.spinUpContainer(workspace.toString(), null);

        assertEquals(1_000_000_000L, capturedHostConfig().getCpuQuota().longValue());
    }

    private HostConfig capturedHostConfig() {
        ArgumentCaptor<HostConfig> captor = ArgumentCaptor.forClass(HostConfig.class);
        verify(createContainerCmd).withHostConfig(captor.capture());
        return captor.getValue();
    }

    private void stubImagePresent() {
        when(dockerClient.inspectImageCmd(IMAGE)).thenReturn(inspectImageCmd);
        when(inspectImageCmd.exec()).thenReturn(inspectImageResponse);
    }

    private void stubImagePull() {
        when(dockerClient.inspectImageCmd(IMAGE)).thenReturn(inspectImageCmd);
        when(inspectImageCmd.exec()).thenThrow(new RuntimeException("No such image"));
        when(dockerClient.pullImageCmd(IMAGE)).thenReturn(pullImageCmd);
        when(pullImageCmd.start()).thenReturn(pullImageCallback);
        when(pullImageCallback.awaitCompletion()).thenReturn(true);
    }

    private void stubContainerCreation() {
        when(dockerClient.createContainerCmd(IMAGE)).thenReturn(createContainerCmd);
        when(createContainerCmd.withHostConfig(any(HostConfig.class))).thenReturn(createContainerCmd);
        when(createContainerCmd.withWorkingDir("/workspace")).thenReturn(createContainerCmd);
        when(createContainerCmd.withEntrypoint("sh")).thenReturn(createContainerCmd);
        when(createContainerCmd.withCmd("-c", "sleep 600")).thenReturn(createContainerCmd);
        when(createContainerCmd.withTty(true)).thenReturn(createContainerCmd);
        when(createContainerCmd.withAttachStdin(true)).thenReturn(createContainerCmd);
        when(createContainerCmd.withAttachStdout(true)).thenReturn(createContainerCmd);
        when(createContainerCmd.withAttachStderr(true)).thenReturn(createContainerCmd);
        when(createContainerCmd.exec()).thenReturn(createContainerResponse);
        when(createContainerResponse.getId()).thenReturn(CONTAINER_ID);
        when(dockerClient.startContainerCmd(CONTAINER_ID)).thenReturn(startContainerCmd);
        when(startContainerCmd.exec()).thenReturn(null);
    }

    private void stubExec(long exitCode, boolean completes) {
        when(dockerClient.execCreateCmd(CONTAINER_ID)).thenReturn(execCreateCmd);
        when(execCreateCmd.withAttachStdout(true)).thenReturn(execCreateCmd);
        when(execCreateCmd.withAttachStderr(true)).thenReturn(execCreateCmd);
        when(execCreateCmd.withCmd("echo", "hi")).thenReturn(execCreateCmd);
        when(execCreateCmd.exec()).thenReturn(execCreateCmdResponse);
        when(execCreateCmdResponse.getId()).thenReturn("exec-1");
        when(dockerClient.execStartCmd("exec-1")).thenReturn(execStartCmd);
        when(execStartCmd.withDetach(false)).thenReturn(execStartCmd);
        when(execStartCmd.withTty(false)).thenReturn(execStartCmd);
        when(execStartCmd.exec(any(ExecStartResultCallback.class))).thenReturn(execCallback);
        when(execCallback.awaitCompletion(anyLong(), any(TimeUnit.class))).thenReturn(completes);
        when(dockerClient.inspectExecCmd("exec-1")).thenReturn(inspectExecCmd);
        when(inspectExecCmd.exec()).thenReturn(inspectExecResponse);
        when(inspectExecResponse.getExitCodeLong()).thenReturn(exitCode);
    }

    private void stubDestroy() {
        when(dockerClient.stopContainerCmd(CONTAINER_ID)).thenReturn(stopContainerCmd);
        when(stopContainerCmd.exec()).thenReturn(null);
        when(dockerClient.removeContainerCmd(CONTAINER_ID)).thenReturn(removeContainerCmd);
        when(removeContainerCmd.withForce(true)).thenReturn(removeContainerCmd);
        when(removeContainerCmd.exec()).thenReturn(null);
    }
}
