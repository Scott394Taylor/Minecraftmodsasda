/**
 * Town Hall "Nations" tab and its windows (Phase 3: diplomacy overview, proposal composer, ledger; Phase 4 market;
 * Phase 5 projects). Added the way Colony Trade and Colony Relations add theirs: ScreenEvent.Init.Post on the Town Hall
 * window and BlockUI's public Loader, no Mixin. The listener runs at EventPriority.LOWEST and lays out the bookmark
 * column again including Colony Trade's tab (docs/05-ui-network-persistence.md).
 */
package com.aexm.colonynations.ui;
