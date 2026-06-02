package com.warehouse.ui;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.warehouse.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.List;

public class ExternalOrderService {
    private static final Logger logger = LoggerFactory.getLogger(ExternalOrderService.class);
    private static final ExternalOrderService INSTANCE = new ExternalOrderService();
    private static final int HTTP_PORT = 8888;
    private static final Gson gson = new Gson();

    private final List<WarehouseTask> externalQueue = new CopyOnWriteArrayList<>();
    private volatile boolean running = false;

    private ExternalOrderService() {}

    public static ExternalOrderService getInstance() {
        return INSTANCE;
    }

    public void submitTask(WarehouseTask task) {
        externalQueue.add(task);
    }

    public WarehouseTask pollTask() {
        if (externalQueue.isEmpty()) return null;
        return externalQueue.remove(0);
    }

    public void startHttpListener() {
        if (running) return;
        running = true;

        Thread serverThread = new Thread(() -> {
            try (ServerSocket serverSocket = new ServerSocket(HTTP_PORT)) {
                logger.info("External order HTTP service started on port {}", HTTP_PORT);
                while (running) {
                    Socket client = serverSocket.accept();
                    handleClient(client);
                }
            } catch (IOException e) {
                logger.error("HTTP listener error", e);
            }
        }, "external-order-http");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    private void handleClient(Socket client) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
             OutputStream out = client.getOutputStream()) {

            // Read HTTP request
            StringBuilder requestBody = new StringBuilder();
            String line;
            int contentLength = 0;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                if (line.startsWith("Content-Length:")) {
                    contentLength = Integer.parseInt(line.substring(15).trim());
                }
            }
            if (contentLength > 0) {
                char[] body = new char[contentLength];
                reader.read(body, 0, contentLength);
                requestBody.append(body);
            }

            String responseBody;
            int statusCode;

            try {
                JsonObject json = gson.fromJson(requestBody.toString(), JsonObject.class);
                WarehouseTask task = parseOrder(json);
                WarehouseState.getInstance().addTask(task);
                externalQueue.add(task);

                responseBody = "{\"status\":\"ok\",\"taskId\":" + task.getId()
                        + ",\"priority\":\"" + task.getPriority().name() + "\"}";
                statusCode = 200;
                logger.info("HTTP order received: {}", task);
            } catch (Exception e) {
                responseBody = "{\"status\":\"error\",\"message\":\"" + e.getMessage() + "\"}";
                statusCode = 400;
                logger.warn("Invalid HTTP order: {}", requestBody, e);
            }

            String httpResponse = "HTTP/1.1 " + statusCode + " OK\r\n"
                    + "Content-Type: application/json; charset=utf-8\r\n"
                    + "Content-Length: " + responseBody.getBytes(StandardCharsets.UTF_8).length + "\r\n"
                    + "Connection: close\r\n\r\n"
                    + responseBody;
            out.write(httpResponse.getBytes(StandardCharsets.UTF_8));
            out.flush();

        } catch (IOException e) {
            logger.error("Error handling HTTP client", e);
        }
    }

    private WarehouseTask parseOrder(JsonObject json) {
        String typeStr = json.has("type") ? json.get("type").getAsString() : "PICKING";
        TaskType type = TaskType.valueOf(typeStr.toUpperCase());

        String priorityStr = json.has("priority") ? json.get("priority").getAsString() : "NORMAL";
        TaskPriority priority = TaskPriority.valueOf(priorityStr.toUpperCase());

        int pickupX = json.getAsJsonObject("pickup").get("x").getAsInt();
        int pickupY = json.getAsJsonObject("pickup").get("y").getAsInt();
        int deliveryX = json.getAsJsonObject("delivery").get("x").getAsInt();
        int deliveryY = json.getAsJsonObject("delivery").get("y").getAsInt();

        Position pickup = new Position(pickupX, pickupY);
        Position delivery = new Position(deliveryX, deliveryY);

        return new WarehouseTask(type, pickup, delivery, priority);
    }

    public void stop() {
        running = false;
    }
}
