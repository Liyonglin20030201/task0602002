package com.warehouse.agent;

import com.warehouse.model.*;
import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.TickerBehaviour;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import jade.lang.acl.ACLMessage;
import jade.proto.ContractNetInitiator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

public class TaskAgent extends Agent {
    private static final Logger logger = LoggerFactory.getLogger(TaskAgent.class);
    private WarehouseState state;
    private final Queue<WarehouseTask> pendingTasks = new LinkedList<>();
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

        // Generate tasks periodically
        addBehaviour(new TaskGeneratorBehaviour(this, 5000));
        // Process pending tasks
        addBehaviour(new TaskDispatcherBehaviour(this, 3000));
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

            WarehouseTask task;
            if (type == TaskType.PICKING) {
                Position delivery = deliveries.get(random.nextInt(deliveries.size()));
                task = new WarehouseTask(type, shelfAccess, delivery);
            } else {
                Position pickup = pickups.get(random.nextInt(pickups.size()));
                task = new WarehouseTask(type, pickup, shelfAccess);
            }

            state.addTask(task);
            pendingTasks.add(task);
            logger.info("Generated new task: {}", task);
        }
    }

    private class TaskDispatcherBehaviour extends TickerBehaviour {
        public TaskDispatcherBehaviour(Agent a, long period) {
            super(a, period);
        }

        @Override
        protected void onTick() {
            if (pendingTasks.isEmpty()) return;

            // Find robot agents from DF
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

                // Create CFP message
                ACLMessage cfp = new ACLMessage(ACLMessage.CFP);
                for (DFAgentDescription result : results) {
                    cfp.addReceiver(result.getName());
                }
                cfp.setContent("TASK:" + task.getId() + ":"
                        + task.getType().name() + ":"
                        + task.getPickupPosition().getX() + "," + task.getPickupPosition().getY() + ":"
                        + task.getDeliveryPosition().getX() + "," + task.getDeliveryPosition().getY());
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
            double bestBid = Double.MAX_VALUE;

            for (Object obj : responses) {
                ACLMessage response = (ACLMessage) obj;
                if (response.getPerformative() == ACLMessage.PROPOSE) {
                    double bid = Double.parseDouble(response.getContent());
                    if (bid < bestBid) {
                        bestBid = bid;
                        bestProposal = response;
                    }
                }
            }

            if (bestProposal != null) {
                // Accept best bid, reject others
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
                        logger.info("Task {} assigned to robot {} with bid {}",
                                task.getId(), response.getSender().getLocalName(), bestBid);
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
