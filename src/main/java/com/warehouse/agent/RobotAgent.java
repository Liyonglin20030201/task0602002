package com.warehouse.agent;

import com.warehouse.model.*;
import com.warehouse.pathfinding.AStarPathfinder;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.TickerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

public class RobotAgent extends Agent {
    private static final Logger logger = LoggerFactory.getLogger(RobotAgent.class);

    private WarehouseState state;
    private RobotInfo robotInfo;
    private AStarPathfinder pathfinder;
    private List<Position> currentPath;
    private int pathIndex;
    private Position pickupTarget;
    private Position deliveryTarget;
    private int currentTaskId = -1;
    private boolean hasLoad = false;
    private boolean goingToCharge = false;

    @Override
    protected void setup() {
        state = WarehouseState.getInstance();
        Object[] args = getArguments();

        int startX = args != null && args.length > 0 ? (int) args[0] : 1;
        int startY = args != null && args.length > 1 ? (int) args[1] : 1;

        robotInfo = new RobotInfo(getLocalName(), new Position(startX, startY));
        state.registerRobot(robotInfo);
        pathfinder = new AStarPathfinder(state.getMap());
        currentPath = new ArrayList<>();
        pathIndex = 0;

        // Register in DF as robot service
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());
        ServiceDescription sd = new ServiceDescription();
        sd.setType("robot");
        sd.setName(getLocalName());
        dfd.addServices(sd);
        try {
            DFService.register(this, dfd);
        } catch (FIPAException e) {
            logger.error("Failed to register RobotAgent in DF", e);
        }

        logger.info("RobotAgent {} started at position {}", getLocalName(), robotInfo.getPosition());

        addBehaviour(new BidResponseBehaviour());
        addBehaviour(new TaskExecutionBehaviour());
        addBehaviour(new MovementBehaviour(this, 500));
        addBehaviour(new CollisionAvoidanceBehaviour());
    }

    private class BidResponseBehaviour extends CyclicBehaviour {
        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.MatchPerformative(ACLMessage.CFP);
            ACLMessage cfp = myAgent.receive(mt);
            if (cfp != null) {
                ACLMessage reply = cfp.createReply();
                String content = cfp.getContent();

                if (robotInfo.getStatus() == RobotStatus.IDLE && !robotInfo.needsCharging()) {
                    // Parse task info
                    String[] parts = content.split(":");
                    String[] pickupCoords = parts[3].split(",");
                    Position taskPickup = new Position(
                            Integer.parseInt(pickupCoords[0]),
                            Integer.parseInt(pickupCoords[1]));

                    // Calculate bid based on distance + battery
                    double distance = robotInfo.getPosition().distanceTo(taskPickup);
                    double batteryFactor = (100.0 - robotInfo.getBattery()) * 0.1;
                    double bid = distance + batteryFactor;

                    reply.setPerformative(ACLMessage.PROPOSE);
                    reply.setContent(String.valueOf(bid));
                    logger.debug("Robot {} bidding {} for task", getLocalName(), bid);
                } else {
                    reply.setPerformative(ACLMessage.REFUSE);
                    reply.setContent("BUSY");
                }
                myAgent.send(reply);
            } else {
                block();
            }
        }
    }

    private class TaskExecutionBehaviour extends CyclicBehaviour {
        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.or(
                    MessageTemplate.MatchPerformative(ACLMessage.ACCEPT_PROPOSAL),
                    MessageTemplate.MatchPerformative(ACLMessage.REJECT_PROPOSAL));
            ACLMessage msg = myAgent.receive(mt);
            if (msg != null) {
                if (msg.getPerformative() == ACLMessage.ACCEPT_PROPOSAL) {
                    String content = msg.getContent();
                    String[] parts = content.split(":");
                    currentTaskId = Integer.parseInt(parts[1]);
                    String[] pickupCoords = parts[2].split(",");
                    String[] deliveryCoords = parts[3].split(",");

                    pickupTarget = new Position(
                            Integer.parseInt(pickupCoords[0]),
                            Integer.parseInt(pickupCoords[1]));
                    deliveryTarget = new Position(
                            Integer.parseInt(deliveryCoords[0]),
                            Integer.parseInt(deliveryCoords[1]));

                    hasLoad = false;
                    robotInfo.setStatus(RobotStatus.MOVING);
                    robotInfo.setCurrentTaskId(currentTaskId);
                    robotInfo.setTargetPosition(pickupTarget);
                    state.updateRobotStatus(robotInfo.getId(), RobotStatus.MOVING);

                    // Plan path to pickup
                    currentPath = pathfinder.findPath(robotInfo.getPosition(), pickupTarget, getLocalName());
                    pathIndex = 1; // Skip start position
                    logger.info("Robot {} accepted task {}, heading to pickup at {}",
                            getLocalName(), currentTaskId, pickupTarget);
                }
            } else {
                block();
            }
        }
    }

    private class MovementBehaviour extends TickerBehaviour {
        public MovementBehaviour(Agent a, long period) {
            super(a, period);
        }

        @Override
        protected void onTick() {
            if (robotInfo.needsCharging() && !goingToCharge && currentTaskId == -1) {
                goToCharge();
                return;
            }

            if (currentPath.isEmpty() || pathIndex >= currentPath.size()) {
                handleArrival();
                return;
            }

            Position nextPos = currentPath.get(pathIndex);

            // Collision check: is another robot at next position?
            if (state.getMap().isOccupiedByRobot(nextPos.getX(), nextPos.getY(), getLocalName())) {
                // Wait or reroute
                logger.debug("Robot {} detected collision at {}, replanning", getLocalName(), nextPos);
                Position target = pathIndex < currentPath.size() ?
                        currentPath.get(currentPath.size() - 1) : robotInfo.getPosition();
                Set<Position> avoid = new HashSet<>();
                for (RobotInfo other : state.getAllRobots()) {
                    if (!other.getId().equals(getLocalName())) {
                        avoid.add(other.getPosition());
                    }
                }
                List<Position> newPath = pathfinder.findPathAvoidingPositions(
                        robotInfo.getPosition(), target, getLocalName(), avoid);
                if (!newPath.isEmpty()) {
                    currentPath = newPath;
                    pathIndex = 1;
                } else {
                    robotInfo.setStatus(RobotStatus.WAITING);
                }
                return;
            }

            // Move to next position
            robotInfo.setPosition(nextPos);
            state.updateRobotPosition(getLocalName(), nextPos);
            robotInfo.consumeBattery(0.5);
            pathIndex++;
        }
    }

    private class CollisionAvoidanceBehaviour extends CyclicBehaviour {
        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.MatchPerformative(ACLMessage.REQUEST);
            ACLMessage msg = myAgent.receive(mt);
            if (msg != null) {
                String content = msg.getContent();
                if (content.startsWith("YIELD:")) {
                    // Another robot asks us to yield
                    String[] parts = content.split(":");
                    int x = Integer.parseInt(parts[1]);
                    int y = Integer.parseInt(parts[2]);
                    Position yieldPos = new Position(x, y);

                    if (robotInfo.getPosition().equals(yieldPos) &&
                            robotInfo.getStatus() == RobotStatus.IDLE) {
                        // Move to an adjacent free cell
                        WarehouseMap map = state.getMap();
                        int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
                        for (int[] d : dirs) {
                            int nx = yieldPos.getX() + d[0];
                            int ny = yieldPos.getY() + d[1];
                            if (map.isWalkable(nx, ny) &&
                                    !map.isOccupiedByRobot(nx, ny, getLocalName())) {
                                robotInfo.setPosition(new Position(nx, ny));
                                state.updateRobotPosition(getLocalName(), robotInfo.getPosition());
                                ACLMessage reply = msg.createReply();
                                reply.setPerformative(ACLMessage.AGREE);
                                myAgent.send(reply);
                                return;
                            }
                        }
                    }
                    ACLMessage reply = msg.createReply();
                    reply.setPerformative(ACLMessage.REFUSE);
                    myAgent.send(reply);
                }
            } else {
                block();
            }
        }
    }

    private void handleArrival() {
        if (currentTaskId == -1) {
            if (goingToCharge) {
                robotInfo.setStatus(RobotStatus.CHARGING);
                state.updateRobotStatus(getLocalName(), RobotStatus.CHARGING);
                goingToCharge = false;
            }
            return;
        }

        if (!hasLoad && robotInfo.getPosition().equals(pickupTarget)) {
            // Arrived at pickup
            robotInfo.setStatus(RobotStatus.LOADING);
            state.updateRobotStatus(getLocalName(), RobotStatus.LOADING);
            state.updateTaskStatus(currentTaskId, TaskStatus.IN_PROGRESS);
            hasLoad = true;

            // Plan path to delivery after brief loading pause
            robotInfo.setTargetPosition(deliveryTarget);
            currentPath = pathfinder.findPath(robotInfo.getPosition(), deliveryTarget, getLocalName());
            pathIndex = 1;
            robotInfo.setStatus(RobotStatus.MOVING);
            state.updateRobotStatus(getLocalName(), RobotStatus.MOVING);
            logger.info("Robot {} picked up load, heading to delivery at {}",
                    getLocalName(), deliveryTarget);

        } else if (hasLoad && robotInfo.getPosition().equals(deliveryTarget)) {
            // Arrived at delivery
            robotInfo.setStatus(RobotStatus.UNLOADING);
            state.updateRobotStatus(getLocalName(), RobotStatus.UNLOADING);
            hasLoad = false;

            // Notify task completion
            notifyTaskComplete();
            currentTaskId = -1;
            robotInfo.setCurrentTaskId(null);
            robotInfo.setTargetPosition(null);
            robotInfo.setStatus(RobotStatus.IDLE);
            state.updateRobotStatus(getLocalName(), RobotStatus.IDLE);
            currentPath = Collections.emptyList();
            logger.info("Robot {} delivered load, now idle", getLocalName());
        }
    }

    private void goToCharge() {
        Position chargingStation = state.getMap().findNearestCharging(robotInfo.getPosition());
        currentPath = pathfinder.findPath(robotInfo.getPosition(), chargingStation, getLocalName());
        pathIndex = 1;
        goingToCharge = true;
        robotInfo.setStatus(RobotStatus.MOVING);
        robotInfo.setTargetPosition(chargingStation);
        state.updateRobotStatus(getLocalName(), RobotStatus.MOVING);
        logger.info("Robot {} heading to charge at {}", getLocalName(), chargingStation);
    }

    private void notifyTaskComplete() {
        // Send INFORM to the TaskAgent
        ACLMessage inform = new ACLMessage(ACLMessage.INFORM);
        inform.addReceiver(new jade.core.AID("taskAgent", jade.core.AID.ISLOCALNAME));
        inform.setContent("DONE:" + currentTaskId);
        inform.setConversationId("task-bid-" + currentTaskId);
        send(inform);
    }

    @Override
    protected void takeDown() {
        try {
            DFService.deregister(this);
        } catch (FIPAException e) {
            logger.error("Error deregistering RobotAgent", e);
        }
        logger.info("RobotAgent {} shutting down", getLocalName());
    }
}
