import { Link } from "react-router-dom";
import { paths } from "../../../shared/routing/paths";
import { starsView } from "../../progression/model/stars";
import { ProfitStrip } from "../../progression/ui/ProfitStrip";
import { StarsBadge } from "../../progression/ui/StarsBadge";
import { HomeResultDay, HomeStanding } from "../api/homeApi";
import { homeStripPoints, rankingView } from "../model/standing";

interface Props {
  standing: HomeStanding | null | undefined;
  lastSevenDays: ReadonlyArray<HomeResultDay> | null | undefined;
}

/**
 * Home's standing: the stars and tier badge ("no stars yet" while unknown), the ranking position
 * with its 7-day trend (hidden before the first ranking), and the 7-day structural profit strip
 * (hidden without days). Links to /standing. Props only.
 */
export function StandingWidget({ standing, lastSevenDays }: Props) {
  const ranking = rankingView(standing);
  const points = homeStripPoints(lastSevenDays);
  // The link's name carries everything the badge and the rank show (both are hidden inside it).
  const name = `${starsView(standing?.stars, standing?.tier).label}${ranking ? `. ${ranking.label}` : ""}`;
  return (
    <section className="home-standing" aria-label="Standing">
      <Link to={paths.standing} className="home-standing__link" aria-label={name}>
        <StarsBadge stars={standing?.stars} tier={standing?.tier} />
        {ranking && (
          <span className="home-standing__rank" data-testid="home-ranking" aria-hidden="true">
            {ranking.text}
            {ranking.trend.arrow && (
              <span className={`trend trend--${ranking.trend.direction}`} data-testid="home-trend" data-direction={ranking.trend.direction}>
                {ranking.trend.arrow}
              </span>
            )}
          </span>
        )}
      </Link>
      {points.length > 0 && (
        <div className="home-standing__strip">
          <span className="home-standing__caption" aria-hidden="true">
            7 days
          </span>
          <ProfitStrip points={points} compact testId="home-strip" />
        </div>
      )}
    </section>
  );
}
