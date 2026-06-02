package com.warehouse.agent;

import com.warehouse.model.*;
import com.warehouse.ui.ExternalOrderService;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.TickerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.ContractNetInitiator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.PriorityBlockingQueue;

public class TaskAgent extends Agent {
    private static final Logger logger = LoggerFactory.getLogger(TaskAgent.class);
    private WarehouseState state;
    private final PriorityBlockingQueue<WarehouseTask> pendingTasks = new PriorityBlockingQueue<>(
            20, (a, b) -> {
        int cmp = Integer.compare(b.getPriority().getWeight(), a.getPriority().getWeight());
        if (cmp != 0) return cmp;
        return Long.compare(a.getCreatedTime(), b.getCreatedTime());
    });
    private final Random random = new Random();

    @Override
    protected void setup() {
        state = WarehouseState.getInstance();
        logger.info("TaskAgent {} started", getLocalName());

        // Register in DF
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());
        ServiceDescription sd = new ServiceDescription();
        sd.setType("task-manager");
        sd.setName("warehouse-task-manager");
        dfd.addServices(sd);
        try {
            DFService.register(this, dfd);
        } catch (FIPAException e) {
            logger.error("Failed to register TaskAgent in DF", e);
        }

        addBehaviour(new TaskGeneratorBehaviour(this, 5000));
        addBehaviour(new TaskDispatcherBehaviour(this, 3000));
        addBehaviour(new ExternalOrderReceiver());
        addBehaviour(new ExternalQueuePollerBehaviour(this, 2000));
    }

    public void submitExternalTask(WarehouseTask task) {
        state.addTask(task);
        pendingTasks.add(task);
        logger.info("External task submitted: {}", task);
    }

    private class ExternalQueuePollerBehaviour extends TickerBehaviour {
        public ExternalQueuePollerBehaviour(Agent a, long period) {
            super(a, period);
        }

        @Override
        protected void onTick() {
            ExternalOrderService service = ExternalOrderService.getInstance();
            WarehouseTask task;
            while ((task = service.pollTask()) != null) {
                pendingTasks.add(task);
                logger.info("Picked up external/UI task: {}", task);
            }
        }
    }

    private class ExternalOrderReceiver extends CyclicBehaviour {
        @Override
        public void action() {
            MessageTemplate mt = MessageTemplate.and(
                    MessageTemplate.MatchPerformative(ACLMessage.REQUEST),
                    MessageTemplate.MatchOntology("external-order"));
            ACLMessage msg = myAgent.receive(mt);
            if (msg != null) {
                String content = msg.getContent();
                // Format: ORDER:TYPE:PICKUP_X,PICKUP_Y:DELIVERY_X,DELIVERY_Y:PRIORITY
                try {
                    String[] parts = content.split(":");
                    TaskType type = TaskType.valueOf(parts[1]);
                    String[] pickupCoords = parts[2].split(",");
                    String[] deliveryCoords = parts[3].split(",");
                    TaskPriority priority = parts.length > 4 ?
                            TaskPriority.valueOf(parts[4]) : TaskPriority.NORMAL;

                    Position pickup = new Position(
                            Integer.parseInt(pickupCoords[0]),
                            Integer.parseInt(pickupCoords[1]));
                    Position delivery = new Position(
                            Integer.parseInt(deliveryCoords[0]),
                            Integer.parseInt(deliveryCoords[1]));

                    WarehouseTask task = new WarehouseTask(type, pickup, delivery, priority);
                    state.addTask(task);
                    pendingTasks.add(task);

                    ACLMessage reply = msg.createReply();
                    reply.setPerformative(ACLMessage.INFORM);
                    reply.setContent("ACCEPTED:" + task.getId());
                    myAgent.send(reply);
                    logger.info("External order received and accepted: {}", task);
                } catch (Exception e) {
                    ACLMessage reply = msg.createReply();
                    reply.setPerformative(ACLMessage.FAILURE);
                    reply.setContent("INVALID_FORMAT:" + e.getMessage());
                    myAgent.send(reply);
                    logger.warn("Invalid external order: {}", content, e);
                }
            } else {
                block();
            }
        }
    }

    private class TaskGeneratorBehaviour extends TickerBehaviour {
        public TaskGeneratorBehaviour(Agent a, long period) {
            super(a, period);
        }

        @Override
        protected void onTick() {
            if (pendingTasks.size() >= 5) return;

            WarehouseMap map = state.getMap();
            List<Position> shelves = map.getShelfPositions();
            List<Position> pickups = map.getPickupPoints();
            List<Position> deliveries = map.getDeliveryPoints();

            TaskType type = random.nextBoolean() ? TaskType.PICKING : TaskType.SHELVING;
            Position shelf = shelves.get(random.nextInt(shelves.size()));
            Position shelfAccess = map.getAdjacentWalkable(shelf);

            // Randomly assign priority with weighted distribution
            TaskPriority priority = randomPriority();

            WarehouseTask task;
            if (type == TaskType.PICKING) {
                Position delivery = deliveries.get(random.nextInt(deliveries.size()));
                task = new WarehouseTask(type, shelfAccess, delivery, priority);
            } else {
                Position pickup = pickups.get(random.nextInt(pickups.size()));
                task = new WarehouseTask(type, pickup, shelfAccess, priority);
            }

            state.addTask(task);
            pendingTasks.add(task);
            logger.info("Generated new task: {}", task);
        }

        private TaskPriority randomPriority() {
            int r = random.nextInt(100);
            if (r < 10) return TaskPriority.URGENT;
            if (r < 30) return TaskPriority.HIGH;
            if (r < 70) return TaskPriority.NORMAL;
            return TaskPriority.LOW;
        }
    }

    private class TaskDispatcherBehaviour extends TickerBehaviour {
        public TaskDispatcherBehaviour(Agent a, long period) {
            super(a, period);
        }

        @Override
        protected void onTick() {
            if (pendingTasks.isEmpty()) return;

            DFAgentDescription template = new DFAgentDescription();
            ServiceDescription sd = new ServiceDescription();
            sd.setType("robot");
            template.addServices(sd);

            try {
                DFAgentDescription[] results = DFService.search(myAgent, template);
                if (results.length == 0) {
                    logger.debug("No robots available for bidding");
                    return;
                }

                WarehouseTask task = pendingTasks.peek();
                task.setStatus(TaskStatus.BIDDING);
                state.updateTaskStatus(task.getId(), TaskStatus.BIDDING);

                // CFP now includes priority info
                ACLMessage cfp = new ACLMessage(ACLMessage.CFP);
                for (DFAgentDescription result : results) {
                    cfp.addReceiver(result.getName());
                }
                cfp.setContent("TASK:" + task.getId() + ":"
                        + task.getType().name() + ":"
                        + task.getPickupPosition().getX() + "," + task.getPickupPosition().getY() + ":"
                        + task.getDeliveryPosition().getX() + "," + task.getDeliveryPosition().getY() + ":"
                        + task.getPriority().name());
                cfp.setConversationId("task-bid-" + task.getId());
                cfp.setReplyWith("cfp-" + System.currentTimeMillis());

                myAgent.addBehaviour(new TaskBidInitiator(myAgent, cfp, task));

            } catch (FIPAException e) {
                logger.error("Error searching for robots", e);
            }
        }
    }

    private class TaskBidInitiator extends ContractNetInitiator {
        private final WarehouseTask task;

        public TaskBidInitiator(Agent a, ACLMessage cfp, WarehouseTask task) {
            super(a, cfp);
            this.task = task;
        }

        @Override
        protected void handleAllResponses(Vector responses, Vector acceptances) {
            ACLMessage bestProposal = null;
            double bestScore = Double.MAX_VALUE;

            // Urgency bonus: high-priority tasks get more aggressive bid acceptance
            double priorityMultiplier = switch (task.getPriority()) {
                case URGENT -> 0.5;
                case HIGH -> 0.7;
                case NORMAL -> 1.0;
                case LOW -> 1.3;
            };

            // Waiting time escalation: tasks waiting too long get priority boost
            double waitBonus = Math.min(task.getWaitingTimeMs() / 30000.0, 2.0);

            for (Object obj : responses) {
                ACLMessage response = (ACLMessage) obj;
                if (response.getPerformative() == ACLMessage.PROPOSE) {
                    double rawBid = Double.parseDouble(response.getContent());
                    // Adjusted score: lower = better candidate
                    double adjustedScore = rawBid * priorityMultiplier - waitBonus;
                    if (adjustedScore < bestScore) {
                        bestScore = adjustedScore;
                        bestProposal = response;
                    }
                }
            }

            if (bestProposal != null) {
                for (Object obj : responses) {
                    ACLMessage response = (ACLMessage) obj;
                    ACLMessage reply = response.createReply();
                    if (response == bestProposal) {
                        reply.setPerformative(ACLMessage.ACCEPT_PROPOSAL);
                        reply.setContent("TASK:" + task.getId() + ":"
                                + task.getPickupPosition().getX() + "," + task.getPickupPosition().getY() + ":"
                                + task.getDeliveryPosition().getX() + "," + task.getDeliveryPosition().getY());
                        task.setAssignedRobotId(response.getSender().getLocalName());
                        task.setStatus(TaskStatus.ASSIGNED);
                        state.updateTaskStatus(task.getId(), TaskStatus.ASSIGNED);
                        logger.info("Task {} [{}] assigned to robot {} (score={}, priority={}, wait={}s)",
                                task.getId(), task.getPriority().getLabel(),
                                response.getSender().getLocalName(),
                                String.format("%.2f", bestScore),
                                task.getPriority().name(), task.getWaitingTimeMs() / 1000);
                    } else {
                        reply.setPerformative(ACLMessage.REJECT_PROPOSAL);
                    }
                    acceptances.add(reply);
                }
                pendingTasks.poll();
            } else {
                logger.debug("No proposals received for task {}", task.getId());
                task.setStatus(TaskStatus.PENDING);
            }
        }

        @Override
        protected void handleInform(ACLMessage inform) {
            logger.info("Task {} completed by {}", task.getId(), inform.getSender().getLocalName());
            task.setStatus(TaskStatus.COMPLETED);
            state.updateTaskStatus(task.getId(), TaskStatus.COMPLETED);
        }

        @Override
        protected void handleFailure(ACLMessage failure) {
            logger.warn("Task {} failed by {}", task.getId(), failure.getSender().getLocalName());
            task.setStatus(TaskStatus.PENDING);
            task.setAssignedRobotId(null);
            pendingTasks.add(task);
        }
    }

    @Override
    protected void takeDown() {
        try {
            DFService.deregister(this);
        } catch (FIPAException e) {
            logger.error("Error deregistering TaskAgent", e);
        }
        logger.info("TaskAgent {} shutting down", getLocalName());
    }
}
