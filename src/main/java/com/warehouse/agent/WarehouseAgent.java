package com.warehouse.agent;

import com.warehouse.model.*;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.TickerBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WarehouseAgent extends Agent {
    private static final Logger logger = LoggerFactory.getLogger(WarehouseAgent.class);
    private WarehouseState state;

    @Override
    protected void setup() {
        state = WarehouseState.getInstance();
        logger.info("WarehouseAgent {} started", getLocalName());

        addBehaviour(new MapQueryBehaviour());
        addBehaviour(new EnvironmentUpdateBehaviour(this, 2000));
    }

    private class MapQueryBehaviour extends CyclicBehaviour {
        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.MatchPerformative(ACLMessage.QUERY_REF);
            ACLMessage msg = myAgent.receive(mt);
            if (msg != null) {
                String content = msg.getContent();
                ACLMessage reply = msg.createReply();
                reply.setPerformative(ACLMessage.INFORM);

                if ("MAP_INFO".equals(content)) {
                    WarehouseMap map = state.getMap();
                    reply.setContent("MAP:" + map.getWidth() + ":" + map.getHeight());
                } else if (content.startsWith("WALKABLE:")) {
                    String[] parts = content.split(":");
                    int x = Integer.parseInt(parts[1]);
                    int y = Integer.parseInt(parts[2]);
                    reply.setContent("WALKABLE:" + state.getMap().isWalkable(x, y));
                } else if ("CHARGING_STATIONS".equals(content)) {
                    StringBuilder sb = new StringBuilder("STATIONS:");
                    for (Position p : state.getMap().getChargingStations()) {
                        sb.append(p.getX()).append(",").append(p.getY()).append(";");
                    }
                    reply.setContent(sb.toString());
                }

                myAgent.send(reply);
            } else {
                block();
            }
        }
    }

    private class EnvironmentUpdateBehaviour extends TickerBehaviour {
        public EnvironmentUpdateBehaviour(Agent a, long period) {
            super(a, period);
        }

        @Override
        protected void onTick() {
            // Recharge robots on charging stations
            for (RobotInfo robot : state.getAllRobots()) {
                Position pos = robot.getPosition();
                if (state.getMap().getCell(pos.getX(), pos.getY()) == CellType.CHARGING_STATION) {
                    if (robot.getBattery() < 100.0) {
                        robot.setBattery(Math.min(100.0, robot.getBattery() + 5.0));
                        if (robot.getBattery() >= 95.0) {
                            robot.setStatus(RobotStatus.IDLE);
                        }
                    }
                }
            }
        }
    }

    @Override
    protected void takeDown() {
        logger.info("WarehouseAgent {} shutting down", getLocalName());
    }
}
