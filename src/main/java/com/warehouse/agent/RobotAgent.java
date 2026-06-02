package com.warehouse.agent;

import com.warehouse.model.*;
import com.warehouse.pathfinding.AStarPathfinder;
import jade.core.AID;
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
    private TaskPriority currentTaskPriority = TaskPriority.NORMAL;
    private boolean hasLoad = false;
    private boolean goingToCharge = false;
    private boolean waitingForYield = false;
    private int yieldWaitTicks = 0;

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
        addBehaviour(new YieldResponseHandler());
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
                    String[] parts = content.split(":");
                    String[] pickupCoords = parts[3].split(",");
                    Position taskPickup = new Position(
                            Integer.parseInt(pickupCoords[0]),
                            Integer.parseInt(pickupCoords[1]));

                    // Parse priority from CFP
                    TaskPriority taskPriority = TaskPriority.NORMAL;
                    if (parts.length > 5) {
                        try { taskPriority = TaskPriority.valueOf(parts[5]); } catch (Exception ignored) {}
                    }

                    double distance = robotInfo.getPosition().distanceTo(taskPickup);
                    double batteryFactor = (100.0 - robotInfo.getBattery()) * 0.1;

                    // High-priority tasks get a bid discount (robot more willing to accept)
                    double priorityDiscount = switch (taskPriority) {
                        case URGENT -> 0.6;
                        case HIGH -> 0.8;
                        case NORMAL -> 1.0;
                        case LOW -> 1.2;
                    };

                    double bid = (distance + batteryFactor) * priorityDiscount;

                    reply.setPerformative(ACLMessage.PROPOSE);
                    reply.setContent(String.valueOf(bid));
                    logger.debug("Robot {} bidding {} for task (priority={})",
                            getLocalName(), bid, taskPriority);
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

                    // Retrieve task priority
                    WarehouseTask task = state.getTask(currentTaskId);
                    currentTaskPriority = task != null ? task.getPriority() : TaskPriority.NORMAL;

                    hasLoad = false;
                    robotInfo.setStatus(RobotStatus.MOVING);
                    robotInfo.setCurrentTaskId(currentTaskId);
                    robotInfo.setTargetPosition(pickupTarget);
                    state.updateRobotStatus(robotInfo.getId(), RobotStatus.MOVING);

                    currentPath = pathfinder.findPath(robotInfo.getPosition(), pickupTarget, getLocalName());
                    pathIndex = 1;
                    logger.info("Robot {} accepted task {} [{}], heading to pickup at {}",
                            getLocalName(), currentTaskId, currentTaskPriority.getLabel(), pickupTarget);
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
            if (waitingForYield) {
                yieldWaitTicks++;
                // If waited too long (3 ticks = 1.5s), give up and reroute
                if (yieldWaitTicks > 3) {
                    waitingForYield = false;
                    yieldWaitTicks = 0;
                    replanPath();
                }
                return;
            }

            if (robotInfo.needsCharging() && !goingToCharge && currentTaskId == -1) {
                goToCharge();
                return;
            }

            if (currentPath.isEmpty() || pathIndex >= currentPath.size()) {
                handleArrival();
                return;
            }

            Position nextPos = currentPath.get(pathIndex);

            // Collision prediction: check next position AND one step ahead
            if (state.getMap().isOccupiedByRobot(nextPos.getX(), nextPos.getY(), getLocalName())) {
                String blockingRobotId = findRobotAt(nextPos);
                if (blockingRobotId != null) {
                    sendYieldRequest(blockingRobotId, nextPos);
                    waitingForYield = true;
                    yieldWaitTicks = 0;
                    robotInfo.setStatus(RobotStatus.WAITING);
                    state.updateRobotStatus(getLocalName(), RobotStatus.WAITING);
                    logger.info("Robot {} requesting yield from {} at {}",
                            getLocalName(), blockingRobotId, nextPos);
                } else {
                    replanPath();
                }
                return;
            }

            // Look-ahead collision prediction: check 2 steps ahead
            if (pathIndex + 1 < currentPath.size()) {
                Position twoAhead = currentPath.get(pathIndex + 1);
                if (state.getMap().isOccupiedByRobot(twoAhead.getX(), twoAhead.getY(), getLocalName())) {
                    String blockingRobotId = findRobotAt(twoAhead);
                    if (blockingRobotId != null) {
                        // Pre-emptively request yield
                        sendYieldRequest(blockingRobotId, twoAhead);
                        logger.debug("Robot {} pre-emptive yield request to {} at {}",
                                getLocalName(), blockingRobotId, twoAhead);
                    }
                }
            }

            // Move to next position
            robotInfo.setPosition(nextPos);
            state.updateRobotPosition(getLocalName(), nextPos);
            robotInfo.consumeBattery(0.5);
            robotInfo.setStatus(RobotStatus.MOVING);
            pathIndex++;
        }
    }

    private void sendYieldRequest(String targetRobotId, Position blockPos) {
        ACLMessage yieldRequest = new ACLMessage(ACLMessage.REQUEST);
        yieldRequest.addReceiver(new AID(targetRobotId, AID.ISLOCALNAME));
        // Include own priority so the other robot can decide whether to yield
        yieldRequest.setContent("YIELD:" + blockPos.getX() + ":" + blockPos.getY()
                + ":" + getLocalName() + ":" + currentTaskPriority.getWeight()
                + ":" + (currentTaskId != -1 ? "ACTIVE" : "IDLE"));
        yieldRequest.setConversationId("yield-" + getLocalName() + "-" + System.currentTimeMillis());
        yieldRequest.setOntology("collision-avoidance");
        send(yieldRequest);
    }

    private class YieldResponseHandler extends CyclicBehaviour {
        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.and(
                    MessageTemplate.or(
                            MessageTemplate.MatchPerformative(ACLMessage.AGREE),
                            MessageTemplate.MatchPerformative(ACLMessage.REFUSE)),
                    MessageTemplate.MatchOntology("collision-avoidance"));
            ACLMessage msg = myAgent.receive(mt);
            if (msg != null) {
                if (msg.getPerformative() == ACLMessage.AGREE) {
                    // Other robot yielded, we can proceed
                    waitingForYield = false;
                    yieldWaitTicks = 0;
                    robotInfo.setStatus(RobotStatus.MOVING);
                    state.updateRobotStatus(getLocalName(), RobotStatus.MOVING);
                    logger.info("Robot {} received yield confirmation from {}",
                            getLocalName(), msg.getSender().getLocalName());
                } else {
                    // Refused to yield, need to replan
                    waitingForYield = false;
                    yieldWaitTicks = 0;
                    replanPath();
                    logger.info("Robot {} yield refused by {}, replanning",
                            getLocalName(), msg.getSender().getLocalName());
                }
            } else {
                block();
            }
        }
    }

    private class CollisionAvoidanceBehaviour extends CyclicBehaviour {
        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.and(
                    MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                    MessageTemplate.MatchOntology("collision-avoidance"));
            ACLMessage msg = myAgent.receive(mt);
            if (msg != null) {
                String content = msg.getContent();
                if (content.startsWith("YIELD:")) {
                    handleYieldRequest(msg, content);
                }
            } else {
                block();
            }
        }

        private void handleYieldRequest(ACLMessage msg, String content) {
            String[] parts = content.split(":");
            int x = Integer.parseInt(parts[1]);
            int y = Integer.parseInt(parts[2]);
            String requesterId = parts[3];
            int requesterPriority = Integer.parseInt(parts[4]);
            String requesterState = parts[5];

            Position yieldPos = new Position(x, y);
            ACLMessage reply = msg.createReply();
            reply.setOntology("collision-avoidance");

            // Decision logic: yield if:
            // 1. We are IDLE (no task) and requester is ACTIVE
            // 2. Requester has higher priority task
            // 3. We are at the requested position and can move
            boolean shouldYield = false;

            if (!robotInfo.getPosition().equals(yieldPos)) {
                // Not actually blocking, refuse politely
                reply.setPerformative(ACLMessage.REFUSE);
                reply.setContent("NOT_BLOCKING");
                myAgent.send(reply);
                return;
            }

            if (robotInfo.getStatus() == RobotStatus.IDLE || robotInfo.getStatus() == RobotStatus.WAITING) {
                shouldYield = true;
            } else if ("ACTIVE".equals(requesterState) && currentTaskId == -1) {
                shouldYield = true;
            } else if (requesterPriority > currentTaskPriority.getWeight()) {
                shouldYield = true;
            }

            if (shouldYield) {
                // Try to move to an adjacent free cell
                WarehouseMap map = state.getMap();
                int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
                for (int[] d : dirs) {
                    int nx = yieldPos.getX() + d[0];
                    int ny = yieldPos.getY() + d[1];
                    if (map.isWalkable(nx, ny)
                            && !map.isOccupiedByRobot(nx, ny, getLocalName())) {
                        Position newPos = new Position(nx, ny);
                        robotInfo.setPosition(newPos);
                        state.updateRobotPosition(getLocalName(), newPos);
                        robotInfo.consumeBattery(0.3);

                        reply.setPerformative(ACLMessage.AGREE);
                        reply.setContent("YIELDED:" + nx + ":" + ny);
                        myAgent.send(reply);
                        logger.info("Robot {} yielded to {} (priority {} > {}), moved to {}",
                                getLocalName(), requesterId,
                                requesterPriority, currentTaskPriority.getWeight(), newPos);

                        // Replan own path if we were going somewhere
                        if (!currentPath.isEmpty() && pathIndex < currentPath.size()) {
                            Position target = currentPath.get(currentPath.size() - 1);
                            currentPath = pathfinder.findPath(newPos, target, getLocalName());
                            pathIndex = 1;
                        }
                        return;
                    }
                }
            }

            // Cannot or won't yield
            reply.setPerformative(ACLMessage.REFUSE);
            reply.setContent("CANNOT_YIELD");
            myAgent.send(reply);
            logger.debug("Robot {} refused yield request from {} (own priority={})",
                    getLocalName(), requesterId, currentTaskPriority.getWeight());
        }
    }

    private void replanPath() {
        if (currentPath.isEmpty() || pathIndex >= currentPath.size()) return;
        Position target = currentPath.get(currentPath.size() - 1);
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
            robotInfo.setStatus(RobotStatus.MOVING);
            state.updateRobotStatus(getLocalName(), RobotStatus.MOVING);
        } else {
            robotInfo.setStatus(RobotStatus.WAITING);
            state.updateRobotStatus(getLocalName(), RobotStatus.WAITING);
        }
    }

    private String findRobotAt(Position pos) {
        for (RobotInfo other : state.getAllRobots()) {
            if (!other.getId().equals(getLocalName()) && other.getPosition().equals(pos)) {
                return other.getId();
            }
        }
        return null;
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
            robotInfo.setStatus(RobotStatus.LOADING);
            state.updateRobotStatus(getLocalName(), RobotStatus.LOADING);
            state.updateTaskStatus(currentTaskId, TaskStatus.IN_PROGRESS);
            hasLoad = true;

            robotInfo.setTargetPosition(deliveryTarget);
            currentPath = pathfinder.findPath(robotInfo.getPosition(), deliveryTarget, getLocalName());
            pathIndex = 1;
            robotInfo.setStatus(RobotStatus.MOVING);
            state.updateRobotStatus(getLocalName(), RobotStatus.MOVING);
            logger.info("Robot {} picked up load, heading to delivery at {}",
                    getLocalName(), deliveryTarget);

        } else if (hasLoad && robotInfo.getPosition().equals(deliveryTarget)) {
            robotInfo.setStatus(RobotStatus.UNLOADING);
            state.updateRobotStatus(getLocalName(), RobotStatus.UNLOADING);
            hasLoad = false;

            notifyTaskComplete();
            currentTaskId = -1;
            currentTaskPriority = TaskPriority.NORMAL;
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
        ACLMessage inform = new ACLMessage(ACLMessage.INFORM);
        inform.addReceiver(new AID("taskAgent", AID.ISLOCALNAME));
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
