package com.warehouse;

import com.warehouse.ui.ExternalOrderService;
import com.warehouse.ui.MonitoringUI;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.AgentContainer;
import jade.wrapper.AgentController;
import jade.wrapper.StaleProxyException;
import javafx.application.Application;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MainLauncher {
    private static final Logger logger = LoggerFactory.getLogger(MainLauncher.class);
    private static final int NUM_ROBOTS = 4;

    public static void main(String[] args) {
        logger.info("Starting Warehouse Multi-Agent Scheduling System");

        // Start external order HTTP service (port 8888)
        ExternalOrderService.getInstance().startHttpListener();
        logger.info("External order service started on port 8888");

        // Start JADE platform in a separate thread
        Thread jadeThread = new Thread(() -> {
            try {
                startJadePlatform();
            } catch (Exception e) {
                logger.error("Failed to start JADE platform", e);
            }
        });
        jadeThread.setDaemon(true);
        jadeThread.start();

        // Give JADE time to start up
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // Launch JavaFX UI on main thread
        Application.launch(MonitoringUI.class, args);
    }

    private static void startJadePlatform() throws StaleProxyException {
        Runtime rt = Runtime.instance();
        Profile profile = new ProfileImpl();
        profile.setParameter(Profile.MAIN_HOST, "localhost");
        profile.setParameter(Profile.MAIN_PORT, "1099");
        profile.setParameter(Profile.GUI, "false");

        AgentContainer mainContainer = rt.createMainContainer(profile);
        logger.info("JADE main container created");

        // Start Warehouse Environment Agent
        AgentController warehouseAgent = mainContainer.createNewAgent(
                "warehouseAgent",
                "com.warehouse.agent.WarehouseAgent",
                null);
        warehouseAgent.start();
        logger.info("WarehouseAgent started");

        // Start Task Agent
        AgentController taskAgent = mainContainer.createNewAgent(
                "taskAgent",
                "com.warehouse.agent.TaskAgent",
                null);
        taskAgent.start();
        logger.info("TaskAgent started");

        // Start Robot Agents at different starting positions
        int[][] startPositions = {
                {1, 1}, {1, 13}, {18, 1}, {18, 13}
        };

        for (int i = 0; i < NUM_ROBOTS; i++) {
            Object[] robotArgs = new Object[]{
                    startPositions[i][0],
                    startPositions[i][1]
            };
            AgentController robotAgent = mainContainer.createNewAgent(
                    "robot" + (i + 1),
                    "com.warehouse.agent.RobotAgent",
                    robotArgs);
            robotAgent.start();
            logger.info("RobotAgent robot{} started at ({}, {})",
                    i + 1, startPositions[i][0], startPositions[i][1]);
        }

        logger.info("All agents started successfully. System is running.");
    }
}
