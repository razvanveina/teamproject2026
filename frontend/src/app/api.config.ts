// export const URL = 'http://TIMW0320.wamas.com'; // Radu
// export const URL = 'http://TIMW0322.wamas.com'; // bAlex
// export const URL = 'http://TIMW0328.wamas.com'; // Mihai
// export const URL = 'http://TIMW0330.wamas.com'; // Fabi
// export const URL = 'http://TIMW0334.wamas.com'; // Steff
// export const URL = 'http://TIMW0342.wamas.com'; // cAlex
// export const URL = 'http://TIMW0357.wamas.com'; // Razvan
//export const URL = 'http://localhost';
export const URL = 'http://' + window.location.hostname;

export const SIM_URL = URL + ':8888'

export const SERVER_URL = URL + ':8080';

// Base address of the backend API. New code takes the URL only from here.
export const API_BASE_URL = SERVER_URL + '/api';

// Where the backend serves the dialog JSON files (static files, not under /api).
export const DIALOGS_BASE_URL = SERVER_URL + '/api/dialogs';
