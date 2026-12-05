/**
 * Districts and Depots (Phase 4), pure Java so it can be unit tested without a game: k-means districts with
 * player boxes ({@link com.aexm.colonyfreight.network.DistrictPlanner}), daily demand
 * ({@link com.aexm.colonyfreight.network.DemandStats}), the reorder-point rule
 * ({@link com.aexm.colonyfreight.network.Replenishment}), automatic forward-stock lists
 * ({@link com.aexm.colonyfreight.network.ForwardStockPlanner}) and the run-length model used as the Phase 4
 * benchmark ({@link com.aexm.colonyfreight.network.RunLengthModel}). See docs/02 sections 1-3.
 */
package com.aexm.colonyfreight.network;
