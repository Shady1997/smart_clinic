/**
 * The access token lives only in memory. The refresh token is an httpOnly,
 * SameSite=Strict cookie the browser sends to /api/v1/auth/* — JavaScript never sees it.
 */
let accessToken: string | null = null;
export const tokenStore = {
  get: () => accessToken,
  set: (t: string | null) => { accessToken = t; },
};
