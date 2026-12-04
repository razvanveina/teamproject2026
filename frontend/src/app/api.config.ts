// Acces din retea: un singur om porneste backend-ul, sim-ul si angular-ul (ng serve pe 0.0.0.0),
// ceilalti intra din browser pe http://<pc-ul lui>:4200 fara sa ruleze nimic local.
// URL-ul backend-ului se ia din adresa din browser, deci cererile merg mereu la pc-ul care
// hosteaza (localhost cand esti pe pc-ul tau, TIMWxxxx cand intri de pe alt pc).
// Pe pc-ul care hosteaza trebuie deschise in firewall porturile 4200, 8080 si 8888.
export const URL = 'http://' + window.location.hostname;

export const SIM_URL = URL + ':8888'

export const SERVER_URL = URL + ':8080';

// Base address of the backend API. New code takes the URL only from here.
export const API_BASE_URL = SERVER_URL + '/api';

// Where the backend serves the dialog JSON files (static files, not under /api).
export const DIALOGS_BASE_URL = SERVER_URL + '/api/dialogs';
