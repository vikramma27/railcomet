// RailKit. Read 27 Dec 2026: https://railkit.in/pricing lists the free plan as "SDK Access
// only" (its REST addresses come with paid plans), the published SDK
// (https://github.com/RAJIV81205/RailKit) is one deliberately scrambled file, and its terms
// forbid working out how it functions. Calling the REST addresses with a free key would go
// around that limit, and running a scrambled file beside this server's secrets would be
// unsafe. So it is not used, whether or not a key is present.
export const railkit = {
  id: 'railkit', name: 'RailKit', label: 'third_party', home: 'https://railkit.in', keyName: 'RAILKIT_KEY',
  quota: { minute: 1, month: 50 },
  blockedBecause: "RailKit's free plan works only through its own sealed Node.js package, which cannot be used here. No key is needed.",
};
