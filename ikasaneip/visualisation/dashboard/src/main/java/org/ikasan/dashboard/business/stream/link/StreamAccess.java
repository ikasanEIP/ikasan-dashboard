package org.ikasan.dashboard.business.stream.link;

import java.util.function.Predicate;

/**
 * What a user may see of the business streams.
 *
 * @param everyStream true when the user is listed every stream. Other users are listed those that have at least one flow
 *                    of a module they may see.
 * @param module says whether the user may see a module. A user who is listed every stream need not see every module.
 */
public record StreamAccess(boolean everyStream, Predicate<String> module)
{
}
