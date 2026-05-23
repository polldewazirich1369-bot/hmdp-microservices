// let commonURL = "http://192.168.50.115:8081";
let commonURL = "/api";
axios.defaults.baseURL = commonURL;
axios.defaults.timeout = 5000;

function getAccessToken() {
  return sessionStorage.getItem("token");
}

function getRefreshToken() {
  return sessionStorage.getItem("refreshToken");
}

function saveTokens(data) {
  if (!data) {
    return;
  }
  if (typeof data === "string") {
    sessionStorage.setItem("token", data);
    return;
  }
  if (data.accessToken) {
    sessionStorage.setItem("token", data.accessToken);
  }
  if (data.refreshToken) {
    sessionStorage.setItem("refreshToken", data.refreshToken);
  }
}

let isRefreshing = false;
let refreshWaiters = [];

function refreshAccessToken() {
  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    return Promise.reject("no refresh token");
  }
  if (isRefreshing) {
    return new Promise((resolve, reject) => refreshWaiters.push({ resolve, reject }));
  }
  isRefreshing = true;
  return axios.post("/user/refresh", { refreshToken: refreshToken }, {
    headers: { authorization: undefined }
  }).then(res => {
    saveTokens(res.data);
    refreshWaiters.forEach(w => w.resolve(res.data.accessToken));
    refreshWaiters = [];
    return res.data.accessToken;
  }).catch(err => {
    refreshWaiters.forEach(w => w.reject(err));
    refreshWaiters = [];
    sessionStorage.removeItem("token");
    sessionStorage.removeItem("refreshToken");
    return Promise.reject(err);
  }).finally(() => {
    isRefreshing = false;
  });
}

axios.interceptors.request.use(
  config => {
    const token = getAccessToken();
    if (token && !config.url.endsWith("/user/refresh")) {
      config.headers['authorization'] = token;
    }
    return config;
  },
  error => Promise.reject(error)
);

axios.interceptors.response.use(function (response) {
  if (!response.data.success) {
    return Promise.reject(response.data.errorMsg);
  }
  return response.data;
}, function (error) {
  const status = error.response && error.response.status;
  const original = error.config;
  if (status === 401 && original && !original._retry && getRefreshToken()) {
    original._retry = true;
    return refreshAccessToken().then(token => {
      original.headers['authorization'] = token;
      return axios(original);
    }).catch(() => {
      setTimeout(() => { location.href = "/login.html"; }, 200);
      return Promise.reject("请先登录");
    });
  }
  if (status === 401) {
    setTimeout(() => { location.href = "/login.html"; }, 200);
    return Promise.reject("请先登录");
  }
  return Promise.reject("服务器异常");
});

axios.defaults.paramsSerializer = function(params) {
  let p = "";
  Object.keys(params).forEach(k => {
    if(params[k]){
      p = p + "&" + k + "=" + params[k]
    }
  })
  return p;
}
const util = {
  commonURL,
  saveTokens,
  getUrlParam(name) {
    let reg = new RegExp("(^|&)" + name + "=([^&]*)(&|$)", "i");
    let r = window.location.search.substr(1).match(reg);
    if (r != null) {
      return decodeURI(r[2]);
    }
    return "";
  },
  formatPrice(val) {
    if (typeof val === 'string') {
      if (isNaN(val)) {
        return null;
      }
      const index = val.lastIndexOf(".");
      let p = "";
      if (index < 0) {
        p = val + "00";
      } else if (index === p.length - 2) {
        p = val.replace("\.", "") + "0";
      } else {
        p = val.replace("\.", "")
      }
      return parseInt(p);
    } else if (typeof val === 'number') {
      if (!val) {
        return null;
      }
      const s = val + '';
      if (s.length === 0) {
        return "0.00";
      }
      if (s.length === 1) {
        return "0.0" + val;
      }
      if (s.length === 2) {
        return "0." + val;
      }
      const i = s.indexOf(".");
      if (i < 0) {
        return s.substring(0, s.length - 2) + "." + s.substring(s.length - 2)
      }
      const num = s.substring(0, i) + s.substring(i + 1);
      if (i === 1) {
        return "0.0" + num;
      }
      if (i === 2) {
        return "0." + num;
      }
      if (i > 2) {
        return num.substring(0, i - 2) + "." + num.substring(i - 2)
      }
    }
  }
}
