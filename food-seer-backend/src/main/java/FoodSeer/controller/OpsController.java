package FoodSeer.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import FoodSeer.dto.OpsBoardDto;
import FoodSeer.dto.OpsSummaryDto;
import FoodSeer.ops.OpsService;
import FoodSeer.ops.OpsWindow;

/**
 * The Command Center's data (Milestone 8). Staff and admins only.
 *
 * <ul>
 * <li>GET /api/ops/summary?window=today|24h|7d: KPIs, stage times, charts,
 * low stock and open incidents.</li>
 * <li>GET /api/ops/board: every open order, oldest first, for the ticket
 * board.</li>
 * </ul>
 */
@CrossOrigin ( "*" )
@RestController
@RequestMapping ( "/api/ops" )
public class OpsController {

    private final OpsService opsService;

    /**
     * @param opsService
     *            builds the numbers
     */
    public OpsController ( final OpsService opsService ) {
        this.opsService = opsService;
    }

    /**
     * @param window
     *            today (default), 24h or 7d; anything else is a 400
     * @return the summary
     */
    @PreAuthorize ( "hasAnyRole('STAFF', 'ADMIN')" )
    @GetMapping ( "/summary" )
    public OpsSummaryDto summary ( @RequestParam ( defaultValue = "today" ) final String window ) {
        return opsService.summary( OpsWindow.parse( window ) );
    }

    /**
     * @return the open orders
     */
    @PreAuthorize ( "hasAnyRole('STAFF', 'ADMIN')" )
    @GetMapping ( "/board" )
    public OpsBoardDto board () {
        return opsService.board();
    }
}
